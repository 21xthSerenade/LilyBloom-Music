package com.lilybloom.music.data.sources

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
import com.lilybloom.music.auth.EncryptedPrefs
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.proxy.ProxyConfig
import com.lilybloom.music.data.proxy.ProxyRouter
import com.lilybloom.music.data.proxy.SourceProxy
import com.lilybloom.music.data.proxy.SourceRoute
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.permits
import com.lilybloom.music.data.sources.addon.AddonAuth
import com.lilybloom.music.data.sources.addon.AddonClient
import com.lilybloom.music.data.sources.addon.AddonException
import com.lilybloom.music.data.sources.addon.AddonQualityOption
import com.lilybloom.music.data.sources.addon.AddonUrlCodec
import com.lilybloom.music.data.sources.addon.DetectedFormat
import com.lilybloom.music.data.sources.addon.SourceFormats
import com.lilybloom.music.data.settings.AudioQuality
import com.lilybloom.music.playback.audio.LosslessOutput
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import java.util.UUID

/** One configured source: which protocol, which index. */
@Serializable
data class SourceConfig(
    val id: String = UUID.randomUUID().toString(),
    val kind: SourceKind,
    /** What the user called it. */
    val label: String = "",
    val baseUrl: String = "",
    /** This source's own proxy decision. */
    val proxy: SourceProxy = SourceProxy(),
    /** JioSaavn is opt-in because catalogue matches can select the wrong recording. */
    val enabled: Boolean = kind != SourceKind.JIOSAAVN,
    /** The addon's `allowDownloads`, as its manifest last said. */
    val allowDownloads: Boolean = true,
    /** The addon's `checkValidLossless`, as its manifest last said. */
    val checkValidLossless: Boolean = false,
    /** The addon's `quality` choices, as its manifest last said. */
    val qualityOptions: List<AddonQualityOption> = emptyList(),
    /** Which of [qualityOptions] the user chose, or null for the first one listed. */
    val pickedQuality: String? = null,
    /** Whether the addon's manifest declares `lilybloomAuth`, as it last said. */
    val lilybloomAuth: Boolean? = null,
) {
    /** The entry of [qualityOptions] in force: the pick while the addon still lists it. */
    val activeQuality: AddonQualityOption?
        get() = qualityOptions.firstOrNull { it.value == pickedQuality } ?: qualityOptions.firstOrNull()

    /** Whether this source is shut out right now because it needs an output that isn't. */
    val awaitsLosslessOutput: Boolean
        get() = checkValidLossless && !LosslessOutput.capable

    /** Whether this is an addon known to be out of date. */
    val needsAddonUpdate: Boolean
        get() = kind == SourceKind.ADDON && lilybloomAuth == false

    /** What the manifest last said, without the parts of the config the user set. */
    internal fun withPolicyOf(other: SourceConfig) =
        copy(
            allowDownloads = other.allowDownloads,
            checkValidLossless = other.checkValidLossless,
            qualityOptions = other.qualityOptions,
            lilybloomAuth = other.lilybloomAuth,
        )

    /** What the sources screen and the player show. */
    val displayName: String
        get() = label.ifBlank {
            baseUrl.takeIf { it.isNotBlank() }
                ?.let { runCatching { Uri.parse(it).host }.getOrNull() }
                ?: kind.label
        }

    /** Whether this has enough filled in to be worth contacting at all. */
    val isComplete: Boolean
        get() = !kind.needsServer || baseUrl.isNotBlank()
}

/** The user's sources, always tried in the fixed order [SourceKind] declares. */
object SourceRegistry {

    private const val TAG = "LilyBloom Music"

    private lateinit var prefs: SharedPreferences

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Every configured source, enabled or not. */
    val configs = MutableStateFlow<List<SourceConfig>>(emptyList())

    /** Built instances, keyed by config id, rebuilt whenever [configs] changes. */
    private var instances: Map<String, MusicSource> = emptyMap()

    fun init(context: Context) {
        prefs = EncryptedPrefs.open(context, "lilybloom_sources", "lilybloom_sources_plain")

        val stored = prefs.getString(KEY_SOURCES, null)?.let(::decodeStored) ?: emptyList()
        val jioOptInMigrationDone = prefs.getBoolean(KEY_JIOSAAVN_OPT_IN_V1, false)
        val after = sourcesForInit(stored, forceJioSaavnOff = !jioOptInMigrationDone)

        publish(after, persist = false)
        if (after != stored || !jioOptInMigrationDone) {
            prefs.edit()
                .putString(KEY_SOURCES, json.encodeToString(ListSerializer(SourceConfig.serializer()), after))
                .putBoolean(KEY_JIOSAAVN_OPT_IN_V1, true)
                .apply()
        }
    }

    /** Built-in seeding and one-time source migrations, kept pure for tests. */
    internal fun sourcesForInit(
        stored: List<SourceConfig>,
        forceJioSaavnOff: Boolean,
    ): List<SourceConfig> {
        val seeded = stored + BUILT_IN_KINDS
            .filter { kind -> stored.none { it.kind == kind } }
            .map { SourceConfig(kind = it) }

        return seeded
            .filterNot { it.kind == SourceKind.MODULE }
            .map { config ->
                when {
                    config.kind == SourceKind.YOUTUBE && !config.enabled -> config.copy(enabled = true)
                    config.kind == SourceKind.JIOSAAVN && forceJioSaavnOff -> config.copy(enabled = false)
                    else -> config
                }
            }
    }

    /** Decodes a stored source list one entry at a time rather than as a single list. */
    private fun decodeStored(raw: String): List<SourceConfig> {
        val elements = runCatching { json.parseToJsonElement(raw).jsonArray }
            .getOrElse { return emptyList() }
        return elements.mapNotNull { element ->
            runCatching { json.decodeFromJsonElement(SourceConfig.serializer(), element) }
                .onFailure { TrackLog.w(TAG, "dropping unreadable stored source: ${it.message}") }
                .getOrNull()
        }
    }

    /** The enabled sources, module first and YouTube last, however they're stored. */
    fun active(): List<MusicSource> {
        val unverified = AddonAuth.standingRefusal() != null
        return enabledConfigs(configs.value)
            .filterNot { it.awaitsLosslessOutput }
            .filterNot { unverified && it.kind == SourceKind.ADDON && it.lilybloomAuth == true }
            .sortedBy { it.kind.rank }
            .mapNotNull { instances[it.id] }
    }

    /** [active], minus the addons whose manifest said `allowDownloads: 0`. */
    fun activeForDownload(): List<MusicSource> =
        active().filter { config(it.configId)?.allowDownloads != false }

    /** Why an enabled addon has no part in downloads right now. */
    enum class DownloadExclusion {
        /** Its manifest says `allowDownloads: 0`. */
        DOWNLOADS_NOT_ALLOWED,

        /** It asks for a lossless output (`checkValidLossless`) and none is connected. */
        NEEDS_LOSSLESS_OUTPUT,
    }

    /** The enabled addons [activeForDownload] leaves out, and why. */
    fun addonsLeftOutOfDownloads(): List<Pair<SourceConfig, DownloadExclusion>> =
        enabledConfigs(configs.value)
            .filter { it.kind == SourceKind.ADDON }
            .mapNotNull { config ->
                when {
                    !config.allowDownloads -> config to DownloadExclusion.DOWNLOADS_NOT_ALLOWED
                    config.awaitsLosslessOutput -> config to DownloadExclusion.NEEDS_LOSSLESS_OUTPUT
                    else -> null
                }
            }

    /** Records what an addon's manifest said about downloads. */
    fun updatePolicy(
        configId: String,
        allowDownloads: Boolean,
        checkValidLossless: Boolean,
        qualityOptions: List<AddonQualityOption>,
        lilybloomAuth: Boolean,
    ) {
        val current = config(configId) ?: return
        if (current.allowDownloads == allowDownloads &&
            current.checkValidLossless == checkValidLossless &&
            current.qualityOptions == qualityOptions &&
            current.lilybloomAuth == lilybloomAuth
        ) {
            return
        }
        TrackLog.d(
            TAG,
            "${current.displayName}: manifest now says allowDownloads=$allowDownloads " +
                "checkValidLossless=$checkValidLossless qualityOptions=${qualityOptions.map { it.value }} " +
                "lilybloomAuth=$lilybloomAuth",
        )
        publish(
            configs.value.map {
                if (it.id == configId) {
                    it.copy(
                        allowDownloads = allowDownloads,
                        checkValidLossless = checkValidLossless,
                        qualityOptions = qualityOptions,
                        lilybloomAuth = lilybloomAuth,
                    )
                } else {
                    it
                }
            },
        )
    }

    /** Records that an addon is out of date because it has no usable manifest. */
    fun markAddonOutdated(configId: String) {
        val current = config(configId) ?: return
        if (current.lilybloomAuth == false) return
        TrackLog.d(TAG, "${current.displayName}: no usable manifest, so it can't declare lilybloomAuth")
        publish(configs.value.map { if (it.id == configId) it.copy(lilybloomAuth = false) else it })
    }

    /** The common eligibility gate used by playback and download source walks. */
    internal fun enabledConfigs(configs: List<SourceConfig>): List<SourceConfig> =
        configs.filter { it.enabled && it.isComplete }

    /** [active], minus the sources the ceiling on the connection in hand does not pay for. */
    fun activeForPlayback(): List<MusicSource> {
        val ceiling = AppSettings.effectiveAudioQuality
        return active().filter { ceiling.permits(it.kind) }
    }

    /** Whether a stream [configId] served may still be played under the ceiling in force. */
    fun permitsForPlayback(
        configId: String?,
        ceiling: AudioQuality = AppSettings.effectiveAudioQuality,
    ): Boolean {
        val kind = configId?.let { config(it)?.kind } ?: return true
        return ceiling.permits(kind)
    }

    fun instance(configId: String): MusicSource? = instances[configId]

    fun config(configId: String): SourceConfig? = configs.value.firstOrNull { it.id == configId }

    /** Drops completed addon track answers for an explicit quality retry. */
    fun clearCompletedAddonTrackCalls() {
        instances.values
            .filterIsInstance<AddonSource>()
            .forEach(AddonSource::clearCompletedTrackCalls)
    }

    fun add(config: SourceConfig) = publish(configs.value + config.tidied())

    fun update(config: SourceConfig) =
        config.tidied().let { tidied ->
            publish(configs.value.map { if (it.id == tidied.id) tidied else it })
        }

    /** The config as it should be stored, rather than as it was typed. */
    private fun SourceConfig.tidied(): SourceConfig =
        if (kind == SourceKind.ADDON) {
            copy(
                baseUrl = AddonClient.normalizeBase(baseUrl),
                proxy = proxy.normalized(),
            )
        } else {
            copy(proxy = proxy.normalized())
        }

    fun remove(configId: String) {
        val target = config(configId) ?: return
        if (target.kind in BUILT_IN_KINDS) return
        publish(configs.value.filterNot { it.id == configId })
    }

    /** Turns one source on or off. */
    fun setEnabled(configId: String, enabled: Boolean) {
        if (!enabled && config(configId)?.kind == SourceKind.YOUTUBE) return
        publish(configs.value.map { if (it.id == configId) it.copy(enabled = enabled) else it })
    }

    /** Puts the addons in [orderedIds], which is the order they will be asked in. */
    fun reorderAddons(orderedIds: List<String>) {
        val addons = configs.value.filter { it.kind.isUserAdded }
        if (addons.size < 2) return
        val byId = addons.associateBy { it.id }
        val moved = orderedIds.mapNotNull(byId::get)
        val missed = addons.filterNot { config -> moved.any { it.id == config.id } }
        val reordered = moved + missed
        if (reordered.map { it.id } == addons.map { it.id }) return
        publish(reordered + configs.value.filterNot { it.kind.isUserAdded })
    }

    private fun publish(next: List<SourceConfig>, persist: Boolean = true) {
        configs.value = next
        val proxyRoutes = next
            .filter { it.kind.isUserAdded && it.baseUrl.isNotBlank() }
            .mapNotNull { config ->
                ProxyRouter.hostOf(config.baseUrl)?.let { host ->
                    SourceRoute(
                        sourceId = config.id,
                        host = host,
                        mode = config.proxy.mode,
                        config = config.proxy.customConfig() ?: ProxyConfig(),
                    )
                }
            }
        if (ProxyRouter.setSourceRoutes(proxyRoutes)) Http.evictConnections()
        val previous = instances
        instances = next.associate { config ->
            val existing = previous[config.id]?.takeIf { it.configuredBy(config) }
            config.id to (existing ?: build(config))
        }
        previous.values.filterNot { it in instances.values }
            .filterIsInstance<AddonSource>()
            .forEach { it.release() }
        if (persist && ::prefs.isInitialized) {
            prefs.edit()
                .putString(KEY_SOURCES, json.encodeToString(ListSerializer(SourceConfig.serializer()), next))
                .apply()
        }
    }

    /** Works out what is at [url] and returns a config that speaks to it. */
    suspend fun identify(url: String, existing: SourceConfig? = null): Result<SourceConfig> {
        val detected = SourceFormats.identify(url).getOrElse { return Result.failure(it) }
        return when (detected) {
            is DetectedFormat.Addon -> Result.success(
                (existing ?: SourceConfig(kind = SourceKind.ADDON)).copy(
                    kind = SourceKind.ADDON,
                    baseUrl = detected.baseUrl,
                    label = detected.manifest.displayName,
                    allowDownloads = detected.manifest.downloadsAllowed,
                    checkValidLossless = detected.manifest.requiresLosslessOutput,
                    qualityOptions = detected.manifest.qualityOptions,
                    lilybloomAuth = detected.manifest.requiresLilyBloomAuth,
                    pickedQuality = existing?.pickedQuality?.takeIf { picked ->
                        detected.manifest.qualityOptions.any { it.value == picked }
                    },
                ),
            )
            is DetectedFormat.ModuleIndex -> Result.success(
                (existing ?: SourceConfig(kind = SourceKind.CUSTOM_MODULE)).copy(
                    kind = SourceKind.CUSTOM_MODULE,
                    baseUrl = detected.url,
                    label = existing?.label.orEmpty(),
                    qualityOptions = emptyList(),
                    pickedQuality = null,
                ),
            )
            is DetectedFormat.Unsupported -> Result.failure(AddonException(detected.reason))
        }
    }

    /** The already-configured source pointing at [url], if there is one. */
    fun duplicateOf(url: String, exceptId: String? = null): SourceConfig? {
        val wanted = canonicalUrl(url)
        if (wanted.isEmpty()) return null
        return configs.value.firstOrNull { it.id != exceptId && canonicalUrl(it.baseUrl) == wanted }
    }

    /** A URL reduced to the form two spellings of the same address share. */
    private fun canonicalUrl(raw: String): String {
        val trimmed = AddonUrlCodec.resolve(raw).trim().trimEnd('/')
        val parsed = trimmed.toHttpUrlOrNull() ?: return trimmed
        val path = parsed.encodedPath.trimEnd('/')
        val query = parsed.encodedQuery?.let { "?$it" }.orEmpty()
        return "${parsed.scheme}://${parsed.host}${if (parsed.port != defaultPort(parsed.scheme)) ":${parsed.port}" else ""}$path$query"
    }

    private fun defaultPort(scheme: String) = if (scheme == "https") 443 else 80

    /** Health-checks a config that hasn't been saved — what the editor's Test button asks. */
    suspend fun probeCandidate(config: SourceConfig): SourceHealth = build(config).health()

    private fun build(config: SourceConfig): MusicSource = when (config.kind) {
        SourceKind.ADDON -> AddonSource(config)
        SourceKind.CUSTOM_MODULE -> ModuleSource(config)
        SourceKind.MODULE -> ModuleSource(config)
        SourceKind.JIOSAAVN -> JioSaavnSource(config)
        SourceKind.YOUTUBE -> YouTubeSource(config)
    }

    /** Whether an already-built instance still matches its stored config. */
    private fun MusicSource.configuredBy(config: SourceConfig): Boolean =
        this is ConfigBacked && this.config.withPolicyOf(config) == config

    /** Implemented by sources that carry their [SourceConfig]. */
    internal interface ConfigBacked {
        val config: SourceConfig
    }

    /** A source-backed track's id, as it travels through the queue. */
    fun trackKey(configId: String, trackId: String) = "$PREFIX$configId$SEPARATOR$trackId"

    /** The `(configId, trackId)` inside a [trackKey]. */
    fun parseTrackKey(key: String): Pair<String, String>? = SourceTrackKeys.parse(key)

    /** The playback URI for a source-backed track; [PlaybackService] resolves it at open time. */
    fun trackUri(configId: String, trackId: String): String =
        Uri.Builder()
            .scheme("lilybloom")
            .authority("source")
            .appendQueryParameter("s", configId)
            .appendQueryParameter("t", trackId)
            .build()
            .toString()

    private val BUILT_IN_KINDS = listOf(SourceKind.JIOSAAVN, SourceKind.YOUTUBE)

    private const val KEY_SOURCES = "sources"
    /** One-shot migration: existing users must explicitly opt in again. */
    private const val KEY_JIOSAAVN_OPT_IN_V1 = "jiosaavn_opt_in_v1"
    private const val PREFIX = "src:"
    private const val SEPARATOR = "::"
}
