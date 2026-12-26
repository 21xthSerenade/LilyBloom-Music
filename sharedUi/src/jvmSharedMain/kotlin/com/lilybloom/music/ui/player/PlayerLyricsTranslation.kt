package com.lilybloom.music.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import org.jetbrains.compose.resources.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.sharedui.resources.*
import com.lilybloom.music.data.LocaleTags
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.lyrics.translationLanguageName
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.Haptics
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Everything the player shows about a lyric translation or romanization. */
internal class LyricsTranslationUi(
    /** The lines the one-line strip reads: the originals, or their translation. */
    val displayedLyrics: List<LyricLine>,
    /** Drawn small under each original line in the panel; null for none. */
    val subLines: List<LyricLine>?,
    val translationState: LyricsTranslationUiState,
    val romanizationState: LyricsTranslationUiState,
    val showingTranslation: Boolean,
    val showingRomanization: Boolean,
    /** Bumped on every switch between versions — the particle motion's trigger. */
    val transition: Int,
    val reduceMotion: Boolean,
    /** The line naming the lyrics' source, or what the translation is doing. */
    val status: String,
    val toggleTranslation: () -> Unit,
    val toggleRomanization: () -> Unit,
)

/**
 * Portrait's local sub-lyrics state, retained by the host while Glass
 * Stage is up. Bound to one lyric document identity and language.
 */
class LyricsTranslationStateHolder {
    // Snapshot state: a bind must recompose readers, never leave a stale
    // unbound capture behind for the toggles to die on.
    internal var boundIdentity: String? by mutableStateOf(null)
        private set
    internal var boundLanguage: String? by mutableStateOf(null)
        private set
    internal val translationState =
        mutableStateOf<LyricsTranslationUiState>(LyricsTranslationUiState.Idle)
    internal val romanizationState =
        mutableStateOf<LyricsTranslationUiState>(LyricsTranslationUiState.Idle)
    internal val displayMode = mutableStateOf(LyricsDisplayMode.Original)
    internal val transition = mutableIntStateOf(0)
    internal val translationJob = mutableStateOf<Job?>(null)
    internal val romanizationJob = mutableStateOf<Job?>(null)

    internal fun isBoundTo(identity: String, language: String): Boolean =
        boundIdentity == identity && boundLanguage == language

    internal fun bind(identity: String, language: String) {
        if (isBoundTo(identity, language)) return
        boundIdentity = identity
        boundLanguage = language
        translationJob.value?.cancel(); translationJob.value = null
        romanizationJob.value?.cancel(); romanizationJob.value = null
        translationState.value = LyricsTranslationUiState.Idle
        romanizationState.value = LyricsTranslationUiState.Idle
        displayMode.value = LyricsDisplayMode.Original
    }

    /** Ready lines and mode survive; an in-flight fetch does not. */
    internal fun onSurfaceDisposed() {
        translationJob.value?.cancel(); translationJob.value = null
        romanizationJob.value?.cancel(); romanizationJob.value = null
        if (translationState.value is LyricsTranslationUiState.Loading) {
            translationState.value = LyricsTranslationUiState.Idle
        }
        if (romanizationState.value is LyricsTranslationUiState.Loading) {
            romanizationState.value = LyricsTranslationUiState.Idle
        }
        val modeReady = when (displayMode.value) {
            LyricsDisplayMode.Translated ->
                translationState.value is LyricsTranslationUiState.Ready
            LyricsDisplayMode.Romanized ->
                romanizationState.value is LyricsTranslationUiState.Ready
            LyricsDisplayMode.Original -> true
        }
        if (!modeReady) displayMode.value = LyricsDisplayMode.Original
    }
}

/**
 * What the strip and panel read: the displayed (translated or romanized)
 * lines, falling back to the raw lines when that version is empty, so a
 * ready-but-empty version never blanks lyrics that are already in hand.
 * Raw lines keep their own timestamps; nothing is shifted.
 */
internal fun displayedLyricsOrRaw(
    displayed: List<LyricLine>,
    raw: List<LyricLine>?,
): List<LyricLine> = displayed.ifEmpty { raw.orEmpty() }

/** The translation and romanization state machine behind the lyric panel: which language. */
@Composable
internal fun rememberLyricsTranslation(
    trackId: String,
    lyrics: List<LyricLine>?,
    lyricsSource: LyricsSource?,
    lyricsUnavailable: Boolean,
    /** What the status line says while the lyrics are still being looked up. */
    loadingText: String,
    haptics: Haptics,
    stateHolder: LyricsTranslationStateHolder? = null,
): LyricsTranslationUi {
    val reduceTranslationMotion by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val configuredLocale = appLanguageTag()
    val preferredTranslation by PlayerSettings.translationLanguage.collectAsStateWithLifecycle()
    val translationLanguage = remember(configuredLocale, preferredTranslation) {
        preferredTranslation.ifBlank {
            if (LocaleTags.isChineseTag(configuredLocale)) {
                LocaleTags.translationWireTarget(configuredLocale)
            } else {
                Locale.forLanguageTag(configuredLocale).language.ifBlank { "en" }
            }
        }
    }
    val translationLanguageName = remember(configuredLocale, translationLanguage) {
        translationLanguageName(translationLanguage, Locale.forLanguageTag(configuredLocale))
    }
    val alreadyInLanguageMessage = stringResource(Res.string.lyrics_already_in_language, translationLanguageName)
    val translationUnavailableMessage = stringResource(Res.string.lyrics_translation_unavailable)
    val alreadyRomanizedMessage = stringResource(Res.string.lyrics_already_romanized)
    val romanizationUnavailableMessage = stringResource(Res.string.lyrics_romanization_unavailable)
    val noLyricsMessage = stringResource(Res.string.lyrics_not_available)
    // Retained holder, bound to this document identity: an Audio/Video
    // swap keeps it, a new document resets it, Glass Stage never sees it.
    val holder = remember(stateHolder) { stateHolder ?: LyricsTranslationStateHolder() }
    val bound = holder.isBoundTo(trackId, translationLanguage)
    LaunchedEffect(holder, trackId, translationLanguage) {
        holder.bind(trackId, translationLanguage)
    }
    val translationStateHolder = holder.translationState
    var translationState by translationStateHolder
    val romanizationStateHolder = holder.romanizationState
    var romanizationState by romanizationStateHolder
    val lyricsDisplayModeHolder = holder.displayMode
    var lyricsDisplayMode by lyricsDisplayModeHolder
    val showingTranslation = bound && lyricsDisplayMode == LyricsDisplayMode.Translated
    val showingRomanization = bound && lyricsDisplayMode == LyricsDisplayMode.Romanized
    val translationTransitionHolder = holder.transition
    var translationTransition by translationTransitionHolder
    val translationJobHolder = holder.translationJob
    var translationJob by translationJobHolder
    val romanizationJobHolder = holder.romanizationJob
    var romanizationJob by romanizationJobHolder
    DisposableEffect(holder) {
        onDispose { holder.onSurfaceDisposed() }
    }
    val displayedLyrics = displayedLyricsOrRaw(
        when (if (bound) lyricsDisplayMode else LyricsDisplayMode.Original) {
            LyricsDisplayMode.Translated ->
                (translationState as? LyricsTranslationUiState.Ready)?.lines ?: lyrics.orEmpty()
            LyricsDisplayMode.Romanized ->
                (romanizationState as? LyricsTranslationUiState.Ready)?.lines ?: lyrics.orEmpty()
            LyricsDisplayMode.Original -> lyrics.orEmpty()
        },
        lyrics,
    )
    val lyricsSubLines = when (if (bound) lyricsDisplayMode else LyricsDisplayMode.Original) {
        LyricsDisplayMode.Translated -> (translationState as? LyricsTranslationUiState.Ready)?.lines
        LyricsDisplayMode.Romanized -> (romanizationState as? LyricsTranslationUiState.Ready)?.lines
        LyricsDisplayMode.Original -> null
    }
    val translationScope = rememberCoroutineScope()
    val toggleTranslation: () -> Unit = toggleTranslation@{
        // Bind on the spot: a tap before the bind effect lands still works.
        if (!holder.isBoundTo(trackId, translationLanguage)) {
            holder.bind(trackId, translationLanguage)
        }
        when (val state = translationState) {
            is LyricsTranslationUiState.Ready -> {
                lyricsDisplayMode = if (showingTranslation) {
                    LyricsDisplayMode.Original
                } else {
                    LyricsDisplayMode.Translated
                }
                translationTransition++
                haptics.play(Haptic.Select)
            }
            LyricsTranslationUiState.Loading -> Unit
            LyricsTranslationUiState.SameLanguage -> {
                haptics.play(Haptic.Tap)
                PlayerPlatform.host.showMessage(alreadyInLanguageMessage)
            }
            LyricsTranslationUiState.Idle -> {
                val source = lyrics.orEmpty()
                if (source.isEmpty()) {
                    PlayerPlatform.host.showMessage(noLyricsMessage)
                    return@toggleTranslation
                }
                haptics.play(Haptic.Tap)
                translationState = LyricsTranslationUiState.Loading
                romanizationJob?.cancel()
                if (romanizationState is LyricsTranslationUiState.Loading) {
                    romanizationState = LyricsTranslationUiState.Idle
                }
                translationJob?.cancel()
                val stateHolder = translationStateHolder
                val modeHolder = lyricsDisplayModeHolder
                val transitionHolder = translationTransitionHolder
                translationJob = translationScope.launch {
                    val result = PlayerPlatform.host.translateLyrics(
                        trackId = trackId,
                        lines = source,
                        targetLanguageTag = translationLanguage,
                    )
                    // A stale flight never writes into a new document.
                    if (!holder.isBoundTo(trackId, translationLanguage)) return@launch
                    when (result) {
                        is LyricsTranslationResult.Translated -> {
                            stateHolder.value = LyricsTranslationUiState.Ready(result.lines)
                            modeHolder.value = LyricsDisplayMode.Translated
                            transitionHolder.intValue++
                            if (holder.isBoundTo(trackId, translationLanguage)) {
                                haptics.play(Haptic.ToggleOn)
                            }
                        }
                        is LyricsTranslationResult.SameLanguage -> {
                            stateHolder.value = LyricsTranslationUiState.SameLanguage
                            if (holder.isBoundTo(trackId, translationLanguage)) {
                                PlayerPlatform.host.showMessage(alreadyInLanguageMessage)
                            }
                        }
                        LyricsTranslationResult.Unavailable -> {
                            stateHolder.value = LyricsTranslationUiState.Idle
                            if (holder.isBoundTo(trackId, translationLanguage)) {
                                PlayerPlatform.host.showMessage(translationUnavailableMessage)
                            }
                        }
                    }
                }
            }
        }
    }
    val toggleRomanization: () -> Unit = toggleRomanization@{
        if (!holder.isBoundTo(trackId, translationLanguage)) {
            holder.bind(trackId, translationLanguage)
        }
        when (val state = romanizationState) {
            is LyricsTranslationUiState.Ready -> {
                lyricsDisplayMode = if (showingRomanization) {
                    LyricsDisplayMode.Original
                } else {
                    LyricsDisplayMode.Romanized
                }
                translationTransition++
                haptics.play(Haptic.Select)
            }
            LyricsTranslationUiState.Loading -> Unit
            LyricsTranslationUiState.SameLanguage -> {
                haptics.play(Haptic.Tap)
                PlayerPlatform.host.showMessage(alreadyRomanizedMessage)
            }
            LyricsTranslationUiState.Idle -> {
                val source = lyrics.orEmpty()
                if (source.isEmpty()) {
                    PlayerPlatform.host.showMessage(noLyricsMessage)
                    return@toggleRomanization
                }
                haptics.play(Haptic.Tap)
                romanizationState = LyricsTranslationUiState.Loading
                translationJob?.cancel()
                if (translationState is LyricsTranslationUiState.Loading) {
                    translationState = LyricsTranslationUiState.Idle
                }
                romanizationJob?.cancel()
                val stateHolder = romanizationStateHolder
                val modeHolder = lyricsDisplayModeHolder
                val transitionHolder = translationTransitionHolder
                romanizationJob = translationScope.launch {
                    val result = PlayerPlatform.host.romanizeLyrics(
                        trackId = trackId,
                        lines = source,
                        targetLanguageTag = translationLanguage,
                    )
                    // A stale flight never writes into a new document.
                    if (!holder.isBoundTo(trackId, translationLanguage)) return@launch
                    when (result) {
                        is LyricsRomanizationResult.Romanized -> {
                            stateHolder.value = LyricsTranslationUiState.Ready(result.lines)
                            modeHolder.value = LyricsDisplayMode.Romanized
                            transitionHolder.intValue++
                            if (holder.isBoundTo(trackId, translationLanguage)) {
                                haptics.play(Haptic.ToggleOn)
                            }
                        }
                        LyricsRomanizationResult.AlreadyRomanized -> {
                            stateHolder.value = LyricsTranslationUiState.SameLanguage
                            if (holder.isBoundTo(trackId, translationLanguage)) {
                                PlayerPlatform.host.showMessage(alreadyRomanizedMessage)
                            }
                        }
                        LyricsRomanizationResult.Unavailable -> {
                            stateHolder.value = LyricsTranslationUiState.Idle
                            if (holder.isBoundTo(trackId, translationLanguage)) {
                                PlayerPlatform.host.showMessage(romanizationUnavailableMessage)
                            }
                        }
                    }
                }
            }
        }
    }
    val status = when {
        bound && translationState is LyricsTranslationUiState.Loading ->
            stringResource(Res.string.translating_lyrics_to, translationLanguageName)
        bound && romanizationState is LyricsTranslationUiState.Loading ->
            stringResource(Res.string.romanizing_lyrics)
        showingTranslation ->
            stringResource(Res.string.lyrics_translated_to, translationLanguageName)
        showingRomanization ->
            stringResource(Res.string.lyrics_romanized)
        bound && translationState is LyricsTranslationUiState.SameLanguage ->
            stringResource(Res.string.lyrics_already_in_language, translationLanguageName)
        bound && romanizationState is LyricsTranslationUiState.SameLanguage ->
            stringResource(Res.string.lyrics_already_romanized)
        lyricsSource != null -> stringResource(Res.string.lyrics_by, lyricsSource.label)
        lyricsUnavailable -> stringResource(Res.string.no_lyrics_found)
        lyrics.isNullOrEmpty() -> loadingText
        else -> stringResource(Res.string.lyrics_saved_with_download)
    }

    return LyricsTranslationUi(
        displayedLyrics = displayedLyrics,
        subLines = lyricsSubLines,
        translationState = if (bound) translationState else LyricsTranslationUiState.Idle,
        romanizationState = if (bound) romanizationState else LyricsTranslationUiState.Idle,
        showingTranslation = showingTranslation,
        showingRomanization = showingRomanization,
        transition = translationTransition,
        reduceMotion = reduceTranslationMotion,
        status = status,
        toggleTranslation = toggleTranslation,
        toggleRomanization = toggleRomanization,
    )
}
