package com.lilybloom.music.ui.fonts

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.lilybloom.music.R
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** One built-in lyric face: the app's bundled faces and the families Android ships. */
data class BuiltInLyricFont(
    val id: String,
    val labelRes: Int,
    val familyName: String?,
)

/** Every built-in lyric face on offer, app and serif first. */
val BuiltInLyricFonts: List<BuiltInLyricFont> = listOf(
    BuiltInLyricFont("app", R.string.lyric_video_font_app, null),
    BuiltInLyricFont("serif", R.string.lyric_video_font_serif, null),
    BuiltInLyricFont("system", R.string.lyric_video_font_system, "sans-serif"),
    BuiltInLyricFont("sans-light", R.string.lyric_video_font_sans_light, "sans-serif-light"),
    BuiltInLyricFont("sans-medium", R.string.lyric_video_font_sans_medium, "sans-serif-medium"),
    BuiltInLyricFont("condensed", R.string.lyric_video_font_condensed, "sans-serif-condensed"),
    BuiltInLyricFont(
        "condensed-light", R.string.lyric_video_font_condensed_light,
        "sans-serif-condensed-light",
    ),
    BuiltInLyricFont("system-serif", R.string.lyric_video_font_system_serif, "serif"),
    BuiltInLyricFont("mono", R.string.lyric_video_font_mono, "monospace"),
    BuiltInLyricFont("cursive", R.string.lyric_video_font_cursive, "cursive"),
    BuiltInLyricFont("casual", R.string.lyric_video_font_casual, "casual"),
    BuiltInLyricFont("small-caps", R.string.lyric_video_font_small_caps, "sans-serif-smallcaps"),
)

/** A built-in face as a platform [Typeface] at [weight], with whether bold must be faked. */
fun builtInTypeface(
    context: Context,
    font: BuiltInLyricFont,
    weight: Int,
): Pair<Typeface, Boolean> {
    fun bundled(id: Int): Typeface? = runCatching {
        androidx.core.content.res.ResourcesCompat.getFont(context, id)
    }.getOrNull()
    return when (font.id) {
        "app" -> {
            val id = when {
                weight <= 400 -> R.font.sf_pro_display_regular
                weight <= 500 -> R.font.sf_pro_display_medium
                weight <= 600 -> R.font.sf_pro_display_semibold
                weight <= 700 -> R.font.sf_pro_display_bold
                else -> R.font.sf_pro_display_heavy
            }
            (bundled(id) ?: Typeface.DEFAULT_BOLD) to false
        }
        "serif" -> when {
            weight <= 400 -> (bundled(R.font.cormorant_garamond_regular)
                ?: Typeface.SERIF) to false
            weight <= 500 -> (bundled(R.font.cormorant_garamond_regular)
                ?: Typeface.SERIF) to true
            weight <= 700 -> (bundled(R.font.cormorant_garamond_bold)
                ?: Typeface.SERIF) to false
            else -> (bundled(R.font.cormorant_garamond_bold) ?: Typeface.SERIF) to true
        }
        else -> {
            val family = font.familyName ?: "sans-serif"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Typeface.create(Typeface.create(family, Typeface.NORMAL), weight.coerceIn(1, 1000), false) to false
            } else {
                val bold = weight >= 600
                Typeface.create(family, if (bold) Typeface.BOLD else Typeface.NORMAL) to
                    (weight >= 800)
            }
        }
    }
}

/** A built-in face as a Compose [FontFamily], for previews and the player. */
fun builtInFontFamily(context: Context, font: BuiltInLyricFont): FontFamily =
    when (font.id) {
        "app" -> FontFamily(
            Font(R.font.sf_pro_display_regular, FontWeight.W400),
            Font(R.font.sf_pro_display_medium, FontWeight.W500),
            Font(R.font.sf_pro_display_semibold, FontWeight.W600),
            Font(R.font.sf_pro_display_bold, FontWeight.W700),
            Font(R.font.sf_pro_display_heavy, FontWeight.W800),
        )
        "serif" -> FontFamily(
            Font(R.font.cormorant_garamond_regular, FontWeight.W400),
            Font(R.font.cormorant_garamond_bold, FontWeight.W700),
        )
        else -> FontFamily(builtInTypeface(context, font, 400).first)
    }

/** The global lyric face as a Compose [FontFamily]. */
fun ImportedFonts.globalFontFamily(context: Context): FontFamily? =
    when (val id = refreshChoice(context)) {
        CHOICE_IMPORTED -> fontFamilyFor(refreshSelected(context))
        "app" -> null
        else -> BuiltInLyricFonts.firstOrNull { it.id == id }
            ?.let { builtInFontFamily(context, it) }
    }

/** The global lyric face as a [Typeface] at [weight], for canvas painters. */
fun ImportedFonts.globalTypeface(
    context: Context,
    weight: Int,
): Pair<Typeface, Boolean> {
    val id = refreshChoice(context)
    if (id == CHOICE_IMPORTED) {
        typefaceFor(refreshSelected(context), weight)?.let { return it }
    }
    val font = BuiltInLyricFonts.firstOrNull { it.id == id } ?: BuiltInLyricFonts.first()
    return builtInTypeface(context, font, weight)
}
