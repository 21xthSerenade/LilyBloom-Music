package com.lilybloom.music.ui.player

import com.lilybloom.music.wear.WearBridge
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.canvas.CanvasRepository
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.data.settings.LastPlayerScreen
import com.lilybloom.music.playback.MusicOnlyPlayback
import com.lilybloom.music.playback.AudioOutputStatus
import com.lilybloom.music.playback.AudioRouting
import com.lilybloom.music.playback.AutoMixVisualFeed
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectOutput
import com.lilybloom.music.playback.cast.CastController
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.ui.fonts.ImportedFonts
import com.lilybloom.music.ui.fonts.globalFontFamily
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The phone's answers to [PlayerHost]: AppSettings, the Media3 Canvas decoder. */
class AndroidPlayerHost(context: Context) : PlayerHost {
    private val app = context.applicationContext

    /** Set by the activity, which owns navigation; the sheet's Equalizer link. */
    @Volatile
    var onOpenEqualizer: (() -> Unit)? = null

    override val equalizerAvailable: Boolean get() = true

    override fun openEqualizer(): Boolean {
        val open = onOpenEqualizer ?: return false
        open()
        return true
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = Handler(Looper.getMainLooper())

    override val autoMixVisualState get() = AutoMixVisualFeed.state

    @Composable
    override fun rememberLyricsFontFamily(): FontFamily? {
        val choice by ImportedFonts.selectedChoice.collectAsStateWithLifecycle()
        val path by ImportedFonts.selectedPath.collectAsStateWithLifecycle()
        return remember(choice, path) { ImportedFonts.globalFontFamily(app) }
    }

    override fun onAutoMixScrubIntent() = AutoMixVisualFeed.cancel()

    @Composable
    override fun autoMixIncomingReveal(
        eased: () -> Float,
        reducedMotion: () -> Boolean,
        generation: Long,
        blur: Boolean,
    ): Modifier = androidAutoMixIncomingReveal(eased, reducedMotion, generation, blur)

    override val supportsAutoMixCanvas: Boolean get() = true


    override val settings: PlayerSettingsSource = object : PlayerSettingsSource {
        override val animatedCanvas get() = AppSettings.animatedCanvas
        override val disableArtistVideo get() = AppSettings.disableArtistVideo
        override val audioQualityCellular get() = AppSettings.audioQualityCellular
        override val audioQualityWifi get() = AppSettings.audioQualityWifi
        override val canvasOverCellular get() = AppSettings.canvasOverCellular
        override val fullBleedArtwork get() = AppSettings.fullBleedArtwork
        override val coverSize get() = AppSettings.coverSize
        override val customArtworkEnabled get() = AppSettings.customArtworkEnabled
        override val customArtworkPath get() = AppSettings.customArtworkPath
        override val seekBarStyle get() = AppSettings.seekBarStyle
        override val volumeBarStyle get() = AppSettings.volumeBarStyle
        override val transportIconStyle get() = AppSettings.transportIconStyle
        override val playerTitleAlignment get() = AppSettings.playerTitleAlignment
        override val playerTitleSize get() = AppSettings.playerTitleSize
        override val artworkCornerStyle get() = AppSettings.artworkCornerStyle
        override val showShuffleRepeatButtons get() = AppSettings.showShuffleRepeatButtons
        override val showPlayerStats get() = AppSettings.showPlayerStats
        override val vinylArtwork get() = AppSettings.vinylArtwork
        override val vinylBeatPulse get() = AppSettings.vinylBeatPulse
        override val vinylRingShine get() = AppSettings.vinylRingShine
        override val vinylArtworkGlow get() = AppSettings.vinylArtworkGlow
        override val vinylRippleRings get() = AppSettings.vinylRippleRings
        override val showTotalDuration get() = AppSettings.showTotalDuration
        override val hideSongStatus get() = AppSettings.hideSongStatus
        override val hideLyricsPreview get() = AppSettings.hideLyricsPreview
        override val showPlayerVolume get() = AppSettings.showPlayerVolume
        override val showQueueHistory get() = AppSettings.showQueueHistory
        override val hidePlayerHandle get() = AppSettings.hidePlayerHandle
        override val hideStatusBar get() = AppSettings.hideStatusBarInPlayer
        override val lastPlayerScreen get() = AppSettings.lastPlayerScreen
        override val playerTheme get() = AppSettings.playerTheme
        override val lyricsBlur get() = AppSettings.lyricsBlur
        override val lyricsOffsetMs get() = AppSettings.lyricsOffsetMs
        override val playbackSpeed get() = AppSettings.playbackSpeed
        override val soundStyle get() = AppSettings.soundStyle
        override val soundPitchSemitones get() = AppSettings.soundPitchSemitones
        override val soundOctave get() = AppSettings.soundOctave
        override val soundRoom get() = AppSettings.soundRoom
        override val bitPerfectEnabled: StateFlow<Boolean> by lazy {
            AppSettings.bitPerfectMode
                .map { it != BitPerfectMode.OFF }
                .stateIn(scope, SharingStarted.Eagerly, AppSettings.bitPerfectMode.value != BitPerfectMode.OFF)
        }
        override val lyricMotionStyle get() = AppSettings.lyricMotionStyle
        override val lyricsSourceOrder get() = AppSettings.lyricsSourceOrder
        override val meteredConnection get() = AppSettings.meteredConnection
        override val streamCeilingOverride get() = AppSettings.streamCeilingOverride
        override val preferUsbDac get() = AppSettings.preferUsbDac
        override val disableSpotifyCanvas get() = AppSettings.disableSpotifyCanvas
        override val prioritizeSpotifyCanvas get() = AppSettings.effectivePrioritizeSpotifyCanvas
        override val reduceAnimation get() = AppSettings.reduceAnimation
        override val reduceDynamicBlur get() = AppSettings.reduceDynamicBlur
        override val liquidGlass get() = AppSettings.liquidGlass
        override val disableBlendEffects get() = AppSettings.disableBlendEffects
        override val showNerdStats get() = AppSettings.showNerdStats
        override val showBestPart get() = AppSettings.showBestPart
        override val showListenTogetherButton get() = AppSettings.showListenTogetherButton
        override val smartAnalysis get() = AppSettings.smartAnalysis
        override val automixDetail get() = AppSettings.automixDetail
        override val automixCooling get() = AppSettings.automixCooling
        override val smartFadeEnabled get() = AppSettings.smartFadeEnabled
        override val autoMixArtwork get() = AppSettings.autoMixArtwork
        override val smartMixInProgress get() = AppSettings.smartMixInProgress
        override val smartMixBlend get() = AppSettings.smartMixBlend
        override val smartMixView get() = AppSettings.smartMixView
        override val smartMixProgress get() = AppSettings.smartMixProgress
        override val smartMixPreview get() = AppSettings.smartMixPreview
        override val smartTransitionWindow get() = AppSettings.smartTransitionWindow
        override val spotifyCanvasAutoHide get() = AppSettings.effectiveSpotifyCanvasAutoHide
        override val syncedLyrics get() = AppSettings.syncedLyrics
        override val translationLanguage get() = AppSettings.translationLanguage
        override val versionAlignmentInProgress get() = AppSettings.versionAlignmentInProgress

        override fun setCoverSize(value: com.lilybloom.music.data.settings.CoverSize) =
            AppSettings.setCoverSize(value)
        override fun setFullBleedArtwork(value: Boolean) =
            AppSettings.setFullBleedArtwork(value)
        override fun setCustomArtworkEnabled(value: Boolean) =
            AppSettings.setCustomArtworkEnabled(value)
        override fun setLastPlayerScreen(value: LastPlayerScreen) = AppSettings.setLastPlayerScreen(value)
        override fun setLyricsOffsetMs(value: Int) = AppSettings.setLyricsOffsetMs(value)
        override fun setPlaybackSpeed(value: Float) = AppSettings.setPlaybackSpeed(value)
        override fun setSoundStyle(value: com.lilybloom.music.playback.SoundStyle) =
            AppSettings.setSoundStyle(value)
        override fun setSoundPitchSemitones(value: Int) = AppSettings.setSoundPitchSemitones(value)
        override fun setSoundOctave(value: com.lilybloom.music.playback.SoundOctave) =
            AppSettings.setSoundOctave(value)
        override fun setSoundRoom(value: com.lilybloom.music.playback.SoundRoom) =
            AppSettings.setSoundRoom(value)
        override fun resetSoundEffects() = AppSettings.resetSoundEffects()
        override fun setLyricMotionStyle(
            value: com.lilybloom.music.data.lyrics.LyricMotionStyle,
        ) = AppSettings.setLyricMotionStyle(value)
        override val karaokeFeature get() = AppSettings.karaokeFeature
        override val karaokeEnabled get() = AppSettings.karaokeEnabled
        override val karaokeMix get() = AppSettings.karaokeMix
        override val karaokeStatus get() = AppSettings.karaokeStatus
        override fun setKaraokeEnabled(on: Boolean) {
            AppSettings.karaokeEnabled.value = on && AppSettings.karaokeFeature.value
        }
        override fun setKaraokeLevel(stem: com.lilybloom.music.ui.player.KaraokeStem, value: Float) =
            AppSettings.setKaraokeLevel(stem, value)
        override fun setMixViewOpen(open: Boolean) {
            AppSettings.mixViewOpen.value = open
        }
    }

    override fun cachedCanvas(song: Song): CanvasArtwork? = CanvasRepository.cached(song)

    override suspend fun canvasFor(song: Song): CanvasArtwork? = CanvasRepository.canvasFor(song)

    override suspend fun bestPartMs(song: Song): Long? =
        com.lilybloom.music.ui.replay.year.BestParts.startFor(app, song)
            .takeIf { it.source != com.lilybloom.music.ui.replay.year.BestPartStart.Source.FALLBACK }
            ?.startMs

    @Composable
    override fun CanvasVideo(spec: CanvasVideoSpec, modifier: Modifier) = AndroidCanvasVideo(spec, modifier)

    override val musicVideoSupported: Boolean get() = true

    @Composable
    override fun MusicVideo(videoId: String, fit: Boolean, onRenderedChanged: (Boolean) -> Unit, modifier: Modifier) =
        AndroidMusicVideo(videoId, fit, onRenderedChanged, modifier)

    override fun showsMusicVideoPicture(videoId: String): Boolean = MusicOnlyPlayback.showsPicture(videoId)

    override val musicVideoAspect: StateFlow<Float> get() = MusicVideoEngine.aspect

    override val musicVideoQuality: StateFlow<MusicVideoQualityUi> get() = MusicVideoEngine.quality

    override val musicVideoUnavailable: StateFlow<Set<String>> get() = MusicVideoEngine.unavailable

    override val musicVideoDiagnostics get() = MusicVideoEngine.diagnostics

    override fun setMusicVideoQuality(height: Int?) = MusicVideoEngine.setQuality(height)

    @Composable
    override fun rememberRemoteArtworkUrl(song: Song?): String? =
        com.lilybloom.music.ui.components.rememberRemoteArtworkUrl(song)

    override val volume: SystemVolume by lazy { CastAwareVolume(MusicStreamVolume(app), scope) }

    @Composable
    override fun rememberAudioOutputs(): List<AudioOutputDevice> {
        val outputs = rememberAndroidAudioOutputs()
        val cast by CastController.state.collectAsStateWithLifecycle()
        val watch by WearBridge.watchOutput.collectAsStateWithLifecycle()
        return if (cast.casting || watch.active) outputs.map { it.copy(isActive = false) } else outputs
    }

    @Composable
    override fun rememberOutputPicker(onOpen: () -> Unit): () -> Unit = rememberAndroidOutputPicker(onOpen)

    override fun selectAudioOutput(id: Int?) {
        if (CastController.state.value.casting) CastController.disconnect(resumeHere = true)
        AudioRouting.select(id)
        WearBridge.leaveWatchOutput()
    }

    override val watchOutput: StateFlow<WatchOutputUi> by lazy {
        WearBridge.watchOutput
            .map { WatchOutputUi(available = it.available, name = it.name, active = it.active) }
            .stateIn(scope, SharingStarted.Eagerly, WatchOutputUi())
    }

    override fun refreshWatchOutput() = WearBridge.refreshWatchOutput(app)

    override fun selectWatchOutput() {
        if (CastController.state.value.casting) CastController.disconnect(resumeHere = false)
        WearBridge.selectWatchOutput()
    }

    override val outputFormat: StateFlow<OutputFormatUi> by lazy {
        combine(AudioOutputStatus.current, BitPerfectOutput.status) { status, bitPerfect ->
            status.toOutputFormat(bitPerfect)
        }.stateIn(
            scope,
            SharingStarted.Eagerly,
            AudioOutputStatus.current.value.toOutputFormat(BitPerfectOutput.status.value),
        )
    }

    override val party: StateFlow<PartyUi> by lazy {
        combine(ListenTogether.state, ListenTogether.unreadChatCount) { state, unread ->
            state.toPartyUi(unread)
        }.stateIn(
            scope,
            SharingStarted.Eagerly,
            ListenTogether.state.value.toPartyUi(ListenTogether.unreadChatCount.value),
        )
    }

    override suspend fun translateLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsTranslationResult =
        when (val result = LyricsTranslation.translate(trackId, lines, targetLanguageTag)) {
            is LyricsTranslation.Result.Translated -> LyricsTranslationResult.Translated(result.lines)
            is LyricsTranslation.Result.SameLanguage -> LyricsTranslationResult.SameLanguage(result.language)
            LyricsTranslation.Result.Unavailable -> LyricsTranslationResult.Unavailable
        }

    override suspend fun romanizeLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsRomanizationResult =
        when (val result = LyricsTranslation.romanize(trackId, lines, targetLanguageTag)) {
            is LyricsTranslation.RomanizationResult.Romanized -> LyricsRomanizationResult.Romanized(result.lines)
            LyricsTranslation.RomanizationResult.AlreadyRomanized -> LyricsRomanizationResult.AlreadyRomanized
            LyricsTranslation.RomanizationResult.Unavailable -> LyricsRomanizationResult.Unavailable
        }

    override fun showMessage(message: String) {
        main.post { Toast.makeText(app, message, Toast.LENGTH_SHORT).show() }
    }

    override val castState: StateFlow<CastUi> by lazy {
        CastController.ensureStarted(app)
        CastController.state
            .map { CastUi(supported = it.supported, connectedName = it.connectedName, connecting = it.connecting) }
            .stateIn(scope, SharingStarted.Eagerly, CastUi())
    }

    @Composable
    override fun CastDialog(hazeState: HazeState, onDismiss: () -> Unit) =
        com.lilybloom.music.ui.components.CastDialog(hazeState = hazeState, onDismiss = onDismiss)

    @Composable
    override fun AudioPipelineDialog(hazeState: HazeState, isPlaying: Boolean, onDismiss: () -> Unit) =
        com.lilybloom.music.ui.components.AudioPipelineDialog(
            hazeState = hazeState,
            onDismiss = onDismiss,
            isPlaying = isPlaying,
        )

    @Composable
    override fun Modifier.liquidGlassSurface(
        shape: CornerBasedShape,
        fallbackColor: Color,
        glassAlpha: Float,
    ): Modifier = lightweightLiquidGlass(
        shape = shape,
        fallbackColor = fallbackColor,
        glassAlpha = glassAlpha,
    )

    @Composable
    override fun rememberPlayerFrost(): PlayerFrost? = null

    override val lyricsShareAvailable: Boolean get() = true

    @Composable
    override fun LyricsShareSheet(
        hazeState: HazeState,
        request: LyricsShareRequest,
        onDismiss: () -> Unit,
    ) = AndroidLyricsShareSheet(hazeState = hazeState, request = request, onDismiss = onDismiss)
}
