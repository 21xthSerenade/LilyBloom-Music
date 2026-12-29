package com.lilybloom.music

import android.app.Application
import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.size.Precision
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.OkHttpClient
import com.lilybloom.music.auth.AuthStore
import com.lilybloom.music.data.DebugLog
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.ArtworkGateInterceptor
import com.lilybloom.music.data.ArtworkSizingInterceptor
import com.lilybloom.music.data.ThumbnailRetry
import com.lilybloom.music.data.YouTubeThumbnailFallback
import com.lilybloom.music.data.lyrics.LyricsTranslation
import androidx.appcompat.app.AppCompatDelegate
import com.lilybloom.music.ui.player.AndroidPlayerHost
import com.lilybloom.music.ui.player.PlayerPlatform
import com.lilybloom.music.data.canvas.CanvasCache
import com.lilybloom.music.data.smb.SmbCoverFetcher
import com.lilybloom.music.data.webdav.WebDavCoilAuth
import com.lilybloom.music.data.canvas.SpotifyToken
import com.lilybloom.music.data.spotify.SpotifyLibrary
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.playback.LastPlayed
import com.lilybloom.music.playback.BoundedContextPersistence
import com.lilybloom.music.playback.OriginalVersion
import com.lilybloom.music.data.innertube.Innertube
import com.lilybloom.music.data.innertube.AndroidStreamHooks
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.scrobbling.LastFM
import com.lilybloom.music.data.scrobbling.ScrobbleRetry
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.SearchHistory
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.stats.ArtistFacts
import com.lilybloom.music.data.stats.ListeningStats
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.download.PlaylistSync
import androidx.work.Configuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.concurrent.thread

class LilyBloomApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLocale.wrap(base))
    }

    init {
        if (!BuildConfig.DEBUG) System.setProperty("slf4j.internal.verbosity", "ERROR")
    }

    /** Asked for on first use rather than at launch; see [PlaylistSync.init]. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    @OptIn(UnstableApi::class)
    @kotlin.OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate() {
        super.onCreate()
        AndroidStreamHooks.installEarly()
        PlayerPlatform.install(AndroidPlayerHost(this))
        com.lilybloom.music.ui.screens.SpeedDialSetting.enabled = AppSettings.homeSpeedDial
        com.lilybloom.music.ui.AppUi.install(com.lilybloom.music.ui.AndroidAppUiHost)
        if (BuildConfig.DEBUG) {
            DebugLog.sink = DebugLog.Sink { level, tag, message, error ->
                when (level) {
                    'D' -> android.util.Log.d(tag, message, error)
                    'I' -> android.util.Log.i(tag, message, error)
                    'W' -> android.util.Log.w(tag, message, error)
                    else -> android.util.Log.e(tag, message, error)
                }
            }
        } else {
            androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_OFF)
            java.util.logging.LogManager.getLogManager().reset()
            java.util.logging.Logger.getLogger("").level = java.util.logging.Level.OFF
        }
        ComposeUiFlags.isAdaptiveRefreshRateEnabled = false
        SpotifyLibrary.auth = SpotifyLibrary.Auth {
            SpotifyToken.accessToken()?.let { SpotifyLibrary.Tokens(it, SpotifyToken.clientToken()) }
        }
        Innertube.appLanguage = { AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag() }
        migrateScriptOnlyAppLocale()
        LyricsTranslation.cacheDir = cacheDir
        authStore = AuthStore(this)
        val backgroundInit = thread(name = "startup-init") {
            SourceRegistry.init(this)
            AndroidStreamHooks.initInnerTubeX(this)
            CanvasCache.init(this)
        }
        val restoredSession = authStore.activeSession
        if (restoredSession != null && authStore.activeAccountId == null) {
            authStore.select(restoredSession.accountId, restoredSession.activeProfileId)
        }
        authStore.cookie = restoredSession?.cookie
        Innertube.cookie = restoredSession?.cookie
        if (restoredSession != null) {
            restoredSession.profiles.firstOrNull { it.profileId == restoredSession.activeProfileId }
                ?.let { Innertube.selectChannel(it.pageId, it.dataSyncId, it.authUser) }
            CoroutineScope(Dispatchers.IO).launch { Innertube.ensureSessionScope() }
        }
        AppSettings.init(this, authStore)
        ScrobbleRetry.install(this)
        com.lilybloom.music.playback.smart.AutomixModels.install(this)
        com.lilybloom.music.data.sources.addon.AddonAuth.init(this)
        com.lilybloom.music.playback.audio.LosslessOutput.init(this)
        ListenTogether.init(this)
        SearchHistory.init(this)
        LastPlayed.init(this)
        BoundedContextPersistence.init(this)
        com.lilybloom.music.playback.PartyPersonalQueueStash.init(this)
        OriginalVersion.init(this)
        val recordInit = thread(name = "startup-records") {
            Downloads.init(this)
        }
        ListeningStats.init(this)
        ArtistFacts.init(this)
        AudioCache.init(this)
        SpotifyToken.init(this)
        AppSettings.consumeVersionUpdate(BuildConfig.VERSION_CODE)
        recordInit.join()
        PlaylistSync.init(this)
        com.lilybloom.music.data.backup.DriveBackup.init(this)
        initLastfm()
        com.lilybloom.music.data.presence.AndroidPresence.install(this)
        com.lilybloom.music.data.remoteconfig.RemoteConfig.install(this)
        backgroundInit.join()
        CoroutineScope(Dispatchers.IO).launch {
            Downloads.reclaimOrphanedPackages(this@LilyBloomApplication)
            Downloads.reclaimOrphanedArtwork(this@LilyBloomApplication)
        }
        ScrobbleRetry.flushAsync()
    }

    /** Coil's own transport, separate from [Http][com.lilybloom.music.data.Http]'s. */
    private val coilHttpClient: OkHttpClient by lazy {
        Http.transportClient.newBuilder()
            // A cover that cannot land in 15s on a weak signal is not
            // coming; fail it so the retry budget and the slot move on
            // instead of one stalled thumbnail holding the gate.
            .callTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .dispatcher(
                okhttp3.Dispatcher().apply {
                    maxRequests = 24
                    maxRequestsPerHost = 6
                },
            )
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header(
                            "User-Agent",
                            "LilyBloomMusic/${BuildConfig.VERSION_NAME} (Android; +https://github.com/21xthSerenade/LilyBloom-Music)",
                        )
                        .build(),
                )
            }
            .build()
    }

    /** Artwork loading, which was previously left entirely on Coil's defaults. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                // Fallback and retry sit outside the gate: their waits and
                // second attempts must not hold a load permit, or a few
                // failing covers stall every other thumbnail behind them.
                add(com.lilybloom.music.data.ArtworkTelemetryInterceptor())
                add(YouTubeThumbnailFallback())
                add(ThumbnailRetry())
                add(ArtworkSizingInterceptor())
                add(ArtworkGateInterceptor())
                add(WebDavCoilAuth())
                add(SmbCoverFetcher.Factory())
                add(SvgDecoder.Factory())
                add(OkHttpNetworkFetcherFactory(callFactory = { coilHttpClient }))
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(256L * 1024 * 1024)
                    .build()
            }
            .crossfade(200)
            .precision(Precision.EXACT)
            .allowHardware(!emulatedGpu)
            .build()

    /** Whether graphics here go through an emulator's GL translator rather than a real GPU. */
    private val emulatedGpu: Boolean by lazy {
        listOf("/vendor/lib64", "/vendor/lib", "/system/lib64", "/system/lib")
            .any { java.io.File("$it/egl/libEGL_emulation.so").exists() }
    }

    private fun initLastfm() {
        val sessionKey = AppSettings.lastfmSessionKey.value
        if (sessionKey.isBlank()) return
        val endpoint = AppSettings.lastfmEndpoint.value.ifBlank { LastFM.DEFAULT_API_ENDPOINT }
        val apiKey = AppSettings.lastfmApiKey.value.trim()
        val secret = AppSettings.lastfmSecret.value.trim()
        if (apiKey.isBlank() || secret.isBlank()) return
        LastFM.configure(
            endpoint = endpoint,
            apiKey = apiKey,
            secret = secret,
            sessionKey = sessionKey,
        )
    }

    companion object {
        lateinit var authStore: AuthStore
            private set

        /** One-time move from region-less script tags to regional ones. */
        private fun migrateScriptOnlyAppLocale() {
            val current = AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
            val replacement = when (current) {
                "zh-Hant" -> "zh-TW"
                "zh-Hans" -> "zh-CN"
                else -> return
            }
            AppCompatDelegate.setApplicationLocales(
                androidx.core.os.LocaleListCompat.forLanguageTags(replacement),
            )
        }
    }
}
