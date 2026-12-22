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
        // SLF4J (through Ktor) has no provider here and says so on System.err, which
        // R8's Log stripping cannot reach. Only errors from its own setup in a release
        // build. In the constructor, ahead of the content providers that can reach it first.
        if (!BuildConfig.DEBUG) System.setProperty("slf4j.internal.verbosity", "ERROR")
    }

    /** Asked for on first use rather than at launch; see [PlaylistSync.init]. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    @OptIn(UnstableApi::class)
    @kotlin.OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate() {
        super.onCreate()
        // The player is drawn by the shared UI module; this is what it reads
        // underneath — settings, the Canvas decoder, outputs, the party.
        AndroidStreamHooks.installEarly()
        PlayerPlatform.install(AndroidPlayerHost(this))
        com.lilybloom.music.ui.screens.SpeedDialSetting.enabled = AppSettings.homeSpeedDial
        com.lilybloom.music.ui.AppUi.install(com.lilybloom.music.ui.AndroidAppUiHost)
        // The shared data layer (lyrics, the YouTube Music client) logs to
        // logcat on debug builds only, as the app's own DebugLog always has.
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
            // R8 strips android.util.Log from a release build (proguard-rules.pro);
            // this stops Media3 composing the lines it would have handed it.
            androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_OFF)
            // java.util.logging reaches logcat without android.util.Log, through
            // the handler Android installs on its root logger — the Discord
            // gateway's connection chatter went out that way.
            java.util.logging.LogManager.getLogManager().reset()
            java.util.logging.Logger.getLogger("").level = java.util.logging.Level.OFF
        }
        // Compose re-votes the window's frame rate from dispatchDraw on every frame (API 35+), and
        // Samsung's View logs each vote together with a stack walk of its caller: measured on an
        // S22, 8,000 lines in two minutes.
        ComposeUiFlags.isAdaptiveRefreshRateEnabled = false
        // The Spotify library and import live in the shared module; the tokens are the WebView's.
        SpotifyLibrary.auth = SpotifyLibrary.Auth {
            SpotifyToken.accessToken()?.let { SpotifyLibrary.Tokens(it, SpotifyToken.clientToken()) }
        }
        // The per-app language picker, which YouTube Music's `hl` follows.
        // Full tag (zh-Hant / zh-Hans preserved); Innertube maps to hl/gl.
        Innertube.appLanguage = { AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag() }
        migrateScriptOnlyAppLocale()
        LyricsTranslation.cacheDir = cacheDir
        // PlaybackService shares this process, so seeding the cookie here means
        // stream resolution is authenticated from the first play onwards.
        authStore = AuthStore(this)
        // Opened off the main thread, alongside everything below: none of these reads a setting or
        // the session, and between them they are the slowest opens at startup — SourceRegistry's
        // encrypted store most of all.
        val backgroundInit = thread(name = "startup-init") {
            SourceRegistry.init(this)
            AndroidStreamHooks.initInnerTubeX(this)
            // Its own directory: canvas clips are looping video, not audio, and belong in a cache
            // AudioCache's own limit and eviction policy were never sized for.
            CanvasCache.init(this)
        }
        // Migration-safe: an old single cookie becomes the first encrypted
        // session, while newer installs restore the profile the listener chose.
        val restoredSession = authStore.activeSession
        if (restoredSession != null && authStore.activeAccountId == null) {
            authStore.select(restoredSession.accountId, restoredSession.activeProfileId)
        }
        authStore.cookie = restoredSession?.cookie
        Innertube.cookie = restoredSession?.cookie
        // Which account that cookie actually acts as. Read here rather than on demand so the
        // answer is usually in hand before the first request needs it: a play registered under the
        // wrong account is indistinguishable, to the listener.
        if (restoredSession != null) {
            // After the cookie, never before: setting the cookie clears any
            // channel the last session was acting as, so restoring the choice
            // first would restore it into the value about to be wiped.
            restoredSession.profiles.firstOrNull { it.profileId == restoredSession.activeProfileId }
                ?.let { Innertube.selectChannel(it.pageId, it.dataSyncId, it.authUser) }
            CoroutineScope(Dispatchers.IO).launch { Innertube.ensureSessionScope() }
        }
        AppSettings.init(this, authStore)
        // The durable scrobble queue: it has to be open before the first listen
        // can be accepted, and delivery starts from the flush below.
        ScrobbleRetry.install(this)
        // After AppSettings: fetches Automix's models as soon as Automix is on,
        // rather than waiting for the first song it would mix.
        com.lilybloom.music.playback.smart.AutomixModels.install(this)
        // Restores the addon token, so the first search after a process restart
        // doesn't have to attest the device again.
        com.lilybloom.music.data.sources.addon.AddonAuth.init(this)
        // Before anything resolves a track: an addon with `checkValidLossless`
        // is gated on this, and the gate reads "no" until it has looked.
        com.lilybloom.music.playback.audio.LosslessOutput.init(this)
        // Restores a party this device is still a member of, so a process death
        // mid-session is something the rest of the party never sees. The socket
        // and the clock offset are not restored — both are re-established on
        // the next connect, which is the only way to be sure they are current.
        ListenTogether.init(this)
        SearchHistory.init(this)
        LastPlayed.init(this)
        BoundedContextPersistence.init(this)
        com.lilybloom.music.playback.PartyPersonalQueueStash.init(this)
        // Which tracks the listener has reverted to YouTube's own upload. Read
        // by [Song.toMediaItem], so it has to be open before the restart
        // snapshot below is turned back into queue items.
        OriginalVersion.init(this)
        // What's already saved to Downloads, and the playlist sync that reads it.
        val recordInit = thread(name = "startup-records") {
            Downloads.init(this)
        }
        // The device's own listening record. Opened here rather than in
        // PlaybackService because the Replay page reads it from the UI side and
        // both live in this process — one owner, one directory.
        ListeningStats.init(this)
        // After AppSettings, whose switch decides whether half of it runs.
        ArtistFacts.init(this)
        // One cache directory can only be opened once per process, and
        // PlaybackService shares this one — so it's opened here, not there.
        AudioCache.init(this)
        // The offscreen WebView that mints a Spotify access token from the
        // listener's own session cookie needs a Context, and nothing in the
        // suspend call chain that reaches it (a track's canvas lookup) has
        // one to hand — see SpotifyToken's doc for why.
        SpotifyToken.init(this)
        // A sideloaded update is just a new APK over the old one, so app data — including whatever
        // the old build left in the image cache — survives it untouched.
        AppSettings.consumeVersionUpdate(BuildConfig.VERSION_CODE)
        recordInit.join()
        // Deliberately still on the main thread: init registers a lifecycle
        // observer, and Android refuses addObserver off it. The join above is
        // what lets it read a record that is already loaded rather than racing
        // the decode.
        PlaylistSync.init(this)
        // Before anything could run a scheduled backup: its worker reads the
        // account and the schedule this loads.
        com.lilybloom.music.data.backup.DriveBackup.init(this)
        // Initialize LastFM with saved settings if available
        initLastfm()
        // The public "apps open right now" count; see Presence.
        com.lilybloom.music.data.presence.AndroidPresence.install(this)
        backgroundInit.join()
        // Offline packages no record points at are reclaimed away from the startup path: a save
        // interrupted by process death, or a re-download whose directory moved, leaves the whole
        // package — segments, lyrics and cover — with nothing that will ever read it.
        CoroutineScope(Dispatchers.IO).launch {
            Downloads.reclaimOrphanedPackages(this@LilyBloomApplication)
            Downloads.reclaimOrphanedArtwork(this@LilyBloomApplication)
        }
        // Listens queued before the app was killed go out now rather than
        // waiting for the next play to trigger a flush. Off the joined thread:
        // a service that is slow to answer must not delay the first frame.
        ScrobbleRetry.flushAsync()
    }

    /** Coil's own transport, separate from [Http][com.lilybloom.music.data.Http]'s playback-tuned
     * client. */
    private val coilHttpClient: OkHttpClient by lazy {
        // Artwork follows the same proxy route as the music it illustrates.
        // The transport client, since WebDAV covers carry their credential
        // per request (WebDavCoilAuth); and a dispatcher of its own, as
        // before, so a screen of artwork never queues audio requests.
        Http.transportClient.newBuilder()
            // Six per host, matching the artwork gate in ArtworkGateInterceptor: nearly every
            // cover comes from one host, and twelve downloads sharing one weak pipe each took
            // longer, timed out more, and fed the retry budget.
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
            // Covers on the WebDAV server need the credential or every one
            // of them 401s — which reads as "this track has no artwork".
            // Coil's own transport never sees Http.client's interceptor, so
            // the header is attached per request instead. See WebDavCoilAuth.
            .components {
                // Outermost: pacing and timing wrap the whole load,
                // retries included, because that is the wait the
                // surface feels. See ArtworkGateInterceptor.
                add(ArtworkGateInterceptor())
                add(WebDavCoilAuth())
                // A larger YouTube cover than the video has 404s; this
                // falls back to the size every video has. See the class.
                add(YouTubeThumbnailFallback())
                // Inside the fallback, so the full-resolution copy gets
                // its retries on a weak connection before the fallback
                // copy is asked for. See the class.
                add(ThumbnailRetry())
                // Covers filed on the SMB share; anything else falls
                // through to Coil's own fetchers. See SmbCoverFetcher.
                add(SmbCoverFetcher.Factory())
                // Artist signatures are usually SVG, which Coil can't
                // decode without this. See ArtistSignatureRepository.
                add(SvgDecoder.Factory())
                // Wikimedia 403s Coil's default client; see [coilHttpClient].
                add(OkHttpNetworkFetcherFactory(callFactory = { coilHttpClient }))
            }
            // A fifth of the heap. Decodes are capped at the size each
            // surface draws (the player's request names its rung, rows and
            // cards resolve to their layout size), so this holds drawn
            // bitmaps, not source-resolution ones.
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    // One cover can sit on several rungs of the artwork ladder at once (row, card,
                    // header, player), each its own cache entry; 256MB keeps roughly a thousand
                    // covers' worth of rungs (a row copy is single-digit kilobytes) before the LRU
                    .maxSizeBytes(256L * 1024 * 1024)
                    .build()
            }
            // Covers arriving with a hard cut read as the list flickering as
            // it scrolls; a short fade reads as them developing.
            .crossfade(200)
            // Exact decodes, pinned. Coil's default is exact today, but the whole artwork ladder
            // rests on a surface getting the size it named: an inexact decode may return a smaller
            // bitmap and the surface stretches it back up, which is a sharp cover drawn soft.
            .precision(Precision.EXACT)
            .allowHardware(!emulatedGpu)
            .build()

    /** Whether graphics here go through an emulator's GL translator rather than a real GPU driver —
     * see [newImageLoader]. */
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

        /** One-time move from region-less script tags to regional ones. Early builds of the
         * Simplified/Traditional picker stored `zh-Hant` / `zh-Hans`. */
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
