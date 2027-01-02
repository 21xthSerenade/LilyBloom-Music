package com.lilybloom.music.ui.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.lilybloom.music.data.LocaleTags
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.data.settings.AppSettings
import android.widget.Toast
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope

internal fun glassStageTranslationTarget(): String {
    val configured = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales()
        .get(0)?.toLanguageTag()?.takeIf { it.isNotBlank() }
        ?: java.util.Locale.getDefault().toLanguageTag()
    return AppSettings.translationLanguage.value.ifBlank {
        if (LocaleTags.isChineseTag(configured)) LocaleTags.translationWireTarget(configured)
        else java.util.Locale.forLanguageTag(configured).language.ifBlank { "en" }
    }
}

internal fun toggleGlassStageLyricSub(
    mode: String,
    lyrics: List<LyricLine>?,
    lyricIdentity: String?,
    uiState: GlassStageUiState,
    context: Context,
    scope: CoroutineScope,
    alreadyInLanguage: String,
    alreadyRomanized: String,
    translationUnavailable: String,
    romanizationUnavailable: String,
) {
    var lyricSubMode by uiState.lyricSubModeState
    var lyricSubLines by uiState.lyricSubLinesState
    var lyricSubLoading by uiState.lyricSubLoadingState
    var lyricSubFor by uiState.lyricSubForState
    var lyricSubJob by uiState.lyricSubJobState
    var lyricSubGeneration by uiState.lyricSubGenerationState
    val sourceLines = lyrics.orEmpty()
    val identity = lyricIdentity ?: return
    if (sourceLines.isEmpty()) return
    if (lyricSubMode == mode && lyricSubFor == identity) {
        lyricSubJob?.cancel(); lyricSubMode = null; lyricSubLines = null
        lyricSubLoading = false; lyricSubFor = null; return
    }
    lyricSubMode = mode; lyricSubLines = null; lyricSubLoading = true
    lyricSubFor = identity
    lyricSubJob?.cancel()
    val generation = ++lyricSubGeneration
    lyricSubJob = scope.launch {
        val target = glassStageTranslationTarget()
        val outcome = if (mode == "roman") {
            glassLyricSubOutcome(
                mode,
                translated = null,
                romanized = LyricsTranslation.romanize(identity, sourceLines, target),
            )
        } else {
            glassLyricSubOutcome(
                mode,
                translated = LyricsTranslation.translate(identity, sourceLines, target),
                romanized = null,
            )
        }
        if (lyricSubMode == mode && generation == lyricSubGeneration &&
            lyricSubFor == identity
        ) {
            lyricSubLines = outcome.lines; lyricSubLoading = false
            if (outcome.lines == null) {
                lyricSubMode = null; lyricSubFor = null
                val notice = when (outcome.notice) {
                    GlassLyricSubNotice.SameLanguage -> alreadyInLanguage
                    GlassLyricSubNotice.AlreadyRomanized -> alreadyRomanized
                    GlassLyricSubNotice.TranslationUnavailable ->
                        translationUnavailable
                    GlassLyricSubNotice.RomanizationUnavailable ->
                        romanizationUnavailable
                    GlassLyricSubNotice.None -> null
                }
                if (notice != null) {
                    Toast.makeText(context, notice, Toast.LENGTH_SHORT).show()
                }
            }
        } else if (generation == lyricSubGeneration) {
            lyricSubLoading = false
        }
    }
}
