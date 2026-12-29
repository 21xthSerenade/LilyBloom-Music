package com.lilybloom.music.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.lilybloom.music.AppLocale
import com.lilybloom.music.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** LilyBloom Music ships as a sideloaded APK off GitHub Releases rather than through a. */
object AppUpdateChecker {

    data class UpdateInfo(
        val version: String,
        val releaseUrl: String,
        val apkUrl: String?,
        /** SHA-256 GitHub published for the asset, without the `sha256:` prefix. */
        val apkSha256: String? = null,
        val apkSize: Long? = null,
        /** Localized Markdown "what's new" for this update, when the release carries it. */
        val notes: String?,
    )

    internal data class UpdateAsset(
        val name: String,
        val url: String,
        val sha256: String?,
        val size: Long?,
    )

    private const val CACHE_SUBDIR = "updates"
    private const val PROMPT_PREFS = "app_update"
    private const val KEY_PROMPTED_VERSION = "prompted_version"
    private const val KEY_NOTES_VERSION = "notes_version"
    private const val KEY_NOTES_ASSET = "notes_asset"
    private const val KEY_NOTES_JSON = "notes_json"
    private const val NOTES_FETCH_TIMEOUT_SECONDS = 5L
    private const val PARTIAL_SUFFIX = ".part"
    private const val MAX_RETRIES = 5
    private const val RETRY_BASE_DELAY_MS = 1_000L

    /** Owns the download so it isn't tied to the activity's composition. */
    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var downloadJob: Job? = null

    /** The request currently in flight, so a cancel can interrupt it mid-read. */
    @Volatile
    private var activeCall: Call? = null

    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/21xthSerenade/LilyBloom-Music/releases/latest"

    private val json = Json { ignoreUnknownKeys = true }

    private val _available = MutableStateFlow<UpdateInfo?>(null)
    val available = _available.asStateFlow()

    /** Where this update's APK download currently stands, for the dialog's progress row. */
    sealed interface DownloadState {
        data object Idle : DownloadState
        data class Downloading(val fraction: Float) : DownloadState
        data class Ready(val file: File) : DownloadState
        data class Failed(val message: String) : DownloadState
    }

    private val _download = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val download = _download.asStateFlow()

    /** Set from the UI thread when the user cancels; polled between network reads. */
    @Volatile
    private var downloadCancelled = false

    /**
     * Check GitHub for a newer release. The prompt is published from the
     * release body first so a slow or missing localized-notes asset can
     * never delay it; when the asset arrives, the notes swap to the app
     * language, then the system language, then English.
     */
    suspend fun check(context: Context? = null) = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(LATEST_RELEASE_URL).build()
            val body = Http.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null else response.body?.string()
            } ?: return@runCatching
            val release = json.parseToJsonElement(body) as? JsonObject ?: return@runCatching
            val tag = release["tag_name"]?.jsonPrimitive?.contentOrNull ?: return@runCatching
            val url = release["html_url"]?.jsonPrimitive?.contentOrNull ?: return@runCatching
            val asset = selectUpdateApk(release, Build.SUPPORTED_ABIS.toList(), BuildConfig.UPDATE_APK_PREFIX)
            val latest = tag.removePrefix("v")
            if (!isNewer(latest, BuildConfig.VERSION_NAME)) return@runCatching

            val appTag = context?.let { AppLocale.storedTag(it) }
            val systemTags = systemLanguageTags(context)
            val releaseBody = release["body"]?.jsonPrimitive?.contentOrNull
            val bodyNotes = UpdateReleaseNotes.select(
                UpdateReleaseNotes.parseBodySections(releaseBody),
                appTag,
                systemTags,
            ) ?: releaseBody

            _available.value = UpdateInfo(
                version = latest,
                releaseUrl = url,
                apkUrl = asset?.url,
                apkSha256 = asset?.sha256,
                apkSize = asset?.size,
                notes = bodyNotes,
            )

            val localized = fetchLocalizedNotes(context, latest, release, appTag, systemTags)
            val current = _available.value
            if (!localized.isNullOrBlank() && current?.version == latest &&
                current.notes != localized
            ) {
                _available.value = current.copy(notes = localized)
            }
        }
    }

    /** System languages in preference order, before any app-language wrap. */
    private fun systemLanguageTags(context: Context?): List<String> {
        val locales = context?.resources?.configuration?.locales
        if (locales != null && !locales.isEmpty) {
            return (0 until locales.size()).map { locales.get(it).toLanguageTag() }
        }
        return listOf(java.util.Locale.getDefault().toLanguageTag())
    }

    /**
     * Localized notes from the release asset, cached per version. Any
     * failure (missing asset, malformed JSON, network error) returns the
     * cached copy for this version when there is one, else null so the
     * release-body notes already shown stay in place.
     */
    private fun fetchLocalizedNotes(
        context: Context?,
        version: String,
        release: JsonObject,
        appTag: String?,
        systemTags: List<String>,
    ): String? {
        val asset = UpdateReleaseNotes.findAsset(release) ?: return null
        val prefs = context?.getSharedPreferences(PROMPT_PREFS, Context.MODE_PRIVATE)
        fun cached(): String? {
            if (prefs?.getString(KEY_NOTES_VERSION, null) != version) return null
            val text = prefs.getString(KEY_NOTES_JSON, null) ?: return null
            return UpdateReleaseNotes.select(
                UpdateReleaseNotes.parseAsset(text),
                appTag,
                systemTags,
            )
        }
        if (prefs?.getString(KEY_NOTES_VERSION, null) == version &&
            prefs.getString(KEY_NOTES_ASSET, null) == asset.cacheKey
        ) {
            cached()?.let { return it }
        }

        val text = runCatching {
            val request = Request.Builder().url(asset.url)
                .header("Accept", "application/json")
                .build()
            val call = Http.client.newCall(request)
            call.timeout().timeout(NOTES_FETCH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            call.execute().use { response ->
                if (!response.isSuccessful) return@use null
                val stream = response.body?.byteStream() ?: return@use null
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = stream.read(buffer)
                    if (read == -1) break
                    if (out.size() + read > UpdateReleaseNotes.MAX_ASSET_BYTES) {
                        return@use null
                    }
                    out.write(buffer, 0, read)
                }
                out.toString(Charsets.UTF_8.name())
            }
        }.getOrNull() ?: return cached()

        val parsed = UpdateReleaseNotes.parseAsset(text)
        if (parsed.isEmpty()) return cached()
        prefs?.edit()
            ?.putString(KEY_NOTES_VERSION, version)
            ?.putString(KEY_NOTES_ASSET, asset.cacheKey)
            ?.putString(KEY_NOTES_JSON, text)
            ?.apply()
        return UpdateReleaseNotes.select(parsed, appTag, systemTags) ?: cached()
    }

    /** One automatic prompt per release; manual update entry points stay available. */
    fun shouldPrompt(context: Context, version: String): Boolean =
        context.getSharedPreferences(PROMPT_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PROMPTED_VERSION, null) != version

    fun markPrompted(context: Context, version: String) {
        context.getSharedPreferences(PROMPT_PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_PROMPTED_VERSION, version).apply()
    }

    /** Wipes any APK left over from a previous run. */
    suspend fun clearCache(context: Context) = withContext(Dispatchers.IO) {
        if (downloadJob?.isActive == true || _download.value is DownloadState.Ready) return@withContext
        File(context.cacheDir, CACHE_SUBDIR).listFiles()?.forEach {
            if (!it.name.endsWith(PARTIAL_SUFFIX)) it.delete()
        }
    }

    /** One release carries the phone app and the TV app. */
    /** Pick this device's APK: its own ABI split first, then the universal file. */
    internal fun selectUpdateApk(
        release: JsonObject,
        supportedAbis: List<String>,
        prefix: String,
    ): UpdateAsset? {
        val apks = release["assets"]?.jsonArray
            ?.mapNotNull { it as? JsonObject }
            ?.mapNotNull { asset ->
                val name = asset["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val url = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val ours = name.startsWith(prefix, ignoreCase = true) &&
                    name.endsWith(".apk", ignoreCase = true) &&
                    asset["state"]?.jsonPrimitive?.contentOrNull == "uploaded"
                if (!ours) return@mapNotNull null
                val digest = asset["digest"]?.jsonPrimitive?.contentOrNull
                    ?.removePrefix("sha256:")
                    ?.takeIf { it.length == 64 }
                val size = asset["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                UpdateAsset(name, url, digest, size)
            }
            .orEmpty()

        fun stem(asset: UpdateAsset) = asset.name.substringBeforeLast('.')
        supportedAbis.forEach { abi ->
            apks.firstOrNull {
                stem(it).endsWith("_$abi", ignoreCase = true) ||
                    stem(it).endsWith("-$abi", ignoreCase = true)
            }?.let { return it }
            if (abi == "arm64-v8a") {
                apks.firstOrNull { asset ->
                    val rest = stem(asset).substringAfter(prefix)
                    rest.none { it == '_' } &&
                        !rest.endsWith("-armeabi-v7a", true) &&
                        !rest.endsWith("-x86_64", true) &&
                        !rest.endsWith("-universal", true)
                }?.let { return it }
            }
        }
        return apks.firstOrNull { stem(it).endsWith("-universal", ignoreCase = true) }
            ?: apks.firstOrNull { asset ->
                stem(asset).substringAfter(prefix).none { it == '_' }
            }
    }

    /** Starts the download on the checker's own scope. */
    fun startDownload(context: Context) {
        if (downloadJob?.isActive == true) return
        val appContext = context.applicationContext
        val previous = downloadJob
        downloadJob = downloadScope.launch {
            previous?.join()
            downloadApk(appContext)
        }
    }

    /** Streams the current update's APK into the app cache. */
    suspend fun downloadApk(context: Context): Unit = withContext(Dispatchers.IO) {
        val info = _available.value ?: return@withContext
        val url = info.apkUrl ?: return@withContext
        downloadCancelled = false
        _download.value = DownloadState.Downloading(0f)

        val dir = File(context.cacheDir, CACHE_SUBDIR).apply { mkdirs() }
        val target = File(dir, "lilybloom-${info.version}.apk")
        val partial = File(dir, target.name + PARTIAL_SUFFIX)
        dir.listFiles()?.forEach { if (it != partial) it.delete() }

        var attempt = 0
        while (true) {
            try {
                if (!transfer(url, partial)) {
                    _download.value = DownloadState.Idle
                    return@withContext
                }
                val failure = verifyDownload(info.apkSize, info.apkSha256, partial)
                if (failure != null) {
                    partial.delete()
                    _download.value = DownloadState.Failed(failure)
                    return@withContext
                }
                if (!partial.renameTo(target)) throw IOException("Couldn't save the downloaded update")
                _download.value = DownloadState.Ready(target)
                return@withContext
            } catch (e: CancellationException) {
                _download.value = DownloadState.Idle
                throw e
            } catch (e: IOException) {
                if (downloadCancelled) {
                    _download.value = DownloadState.Idle
                    return@withContext
                }
                if (++attempt > MAX_RETRIES) {
                    _download.value = DownloadState.Failed(e.message ?: "Download failed")
                    return@withContext
                }
                delay(RETRY_BASE_DELAY_MS shl (attempt - 1))
            } catch (e: Exception) {
                _download.value = if (downloadCancelled) {
                    DownloadState.Idle
                } else {
                    DownloadState.Failed(e.message ?: "Download failed")
                }
                return@withContext
            }
        }
    }

    /** Answers that usually go away on their own, so are worth another attempt. */
    private fun isTransient(code: Int) =
        code == 408 || code == 425 || code == 429 || code >= 500

    /** One pass at fetching [url] into [partial], continuing from whatever is already there. */
    internal fun transfer(url: String, partial: File): Boolean {
        val have = partial.length()
        val request = Request.Builder().url(url)
            .header("Accept-Encoding", "identity")
            .apply { if (have > 0) header("Range", "bytes=$have-") }
            .build()
        val call = Http.client.newCall(request)
        activeCall = call
        try {
            if (downloadCancelled) return false
            call.execute().use { response ->
                if (response.code == 416) {
                    val size = response.header("Content-Range")?.substringAfter("/")?.toLongOrNull()
                    if (size == have) return true
                    partial.delete()
                    throw IOException("Download restarted")
                }
                if (isTransient(response.code)) throw IOException("Download failed: HTTP ${response.code}")
                check(response.isSuccessful) { "Download failed: HTTP ${response.code}" }
                val body = response.body ?: throw IOException("Empty download body")

                val resumed = response.code == 206 && have > 0
                if (resumed) {
                    val start = response.header("Content-Range")
                        ?.removePrefix("bytes ")?.substringBefore("-")?.toLongOrNull()
                    if (start != have) {
                        partial.delete()
                        throw IOException("Server resumed from the wrong place")
                    }
                }
                val offset = if (resumed) have else 0L
                val remaining = body.contentLength().takeIf { it > 0 }
                val total = remaining?.let { it + offset }

                var written = offset
                body.byteStream().use { input ->
                    java.io.FileOutputStream(partial, resumed).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (downloadCancelled) return false
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            written += read
                            total?.let {
                                _download.value =
                                    DownloadState.Downloading((written.toFloat() / it).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
                if (total != null && written != total) throw IOException("Connection closed early")
            }
        } finally {
            activeCall = null
        }
        return true
    }

    /** Stops an in-flight download. */
    fun cancelDownload() {
        downloadCancelled = true
        activeCall?.cancel()
        downloadJob?.cancel()
    }

    /** Checks a finished download against the size and SHA-256 GitHub published for the asset. */
    internal fun verifyDownload(expectedSize: Long?, expectedSha256: String?, file: File): String? {
        if (expectedSize != null && file.length() != expectedSize) {
            return "Downloaded APK size does not match the release"
        }
        if (expectedSha256 != null) {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    digest.update(buffer, 0, read)
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
            if (!expectedSha256.equals(actual, ignoreCase = true)) return "Downloaded APK failed its SHA-256 check"
        }
        return null
    }

    /** Back to square one after a failure, so the dialog offers Download again. */
    fun resetDownload() {
        _download.value = DownloadState.Idle
    }

    /** Hands a downloaded APK to the system installer. */
    fun installApk(context: Context, file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val opened = runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                        .setData(Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.isSuccess
            if (opened) return
        }
        val archive = runCatching { context.packageManager.getPackageArchiveInfo(file.absolutePath, 0) }.getOrNull()
        if (!isExpectedPackage(archive?.packageName, context.packageName)) {
            file.delete()
            _download.value = DownloadState.Failed("Downloaded APK is not ${context.packageName}")
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent(Intent.ACTION_INSTALL_PACKAGE)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                .putExtra(Intent.EXTRA_RETURN_RESULT, true)
                .addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_ACTIVITY_NEW_TASK,
                ),
        )
    }

    /** Whether a downloaded APK's package is the one installed; an unreadable archive is not. */
    internal fun isExpectedPackage(archivePackage: String?, ownPackage: String): Boolean =
        archivePackage != null && archivePackage == ownPackage

    /** A version split into its numeric dotted parts and whether it carries a "-suffix" (e.g.. */
    private data class ParsedVersion(val parts: List<Int>, val beta: List<Int>?)

    private fun parseVersion(raw: String): ParsedVersion {
        val dash = raw.indexOf('-')
        val base = if (dash >= 0) raw.substring(0, dash) else raw
        val beta = if (dash >= 0) {
            raw.substring(dash + 1).removePrefix("beta")
                .split(".").map { it.toIntOrNull() ?: 0 }
        } else {
            null
        }
        return ParsedVersion(base.split(".").map { it.toIntOrNull() ?: 0 }, beta)
    }

    /** Numeric, dot-separated comparison — "1.10" outranks "1.9". */
    internal fun isNewer(latest: String, current: String): Boolean {
        val l = parseVersion(latest)
        val c = parseVersion(current)
        for (i in 0 until maxOf(l.parts.size, c.parts.size)) {
            val a = l.parts.getOrElse(i) { 0 }
            val b = c.parts.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return when {
            l.beta == null -> c.beta != null
            c.beta == null -> false
            else -> {
                var newer = false
                for (i in 0 until maxOf(l.beta.size, c.beta.size)) {
                    val a = l.beta.getOrElse(i) { 0 }
                    val b = c.beta.getOrElse(i) { 0 }
                    if (a != b) { newer = a > b; break }
                }
                newer
            }
        }
    }
}
