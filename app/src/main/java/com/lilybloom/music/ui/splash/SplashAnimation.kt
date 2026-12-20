package com.lilybloom.music.ui.splash

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.R
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private const val APP_NAME = "LilyBloom Music"
private const val APP_SLOGAN = "Your sound in bloom"

/**
 * The mark's box, and so its drawn width: the original lily file is wider
 * than it is tall and fits inside this square. The system splash icon
 * (res/drawable/splash_lily.xml, on the platform's 288dp no-background
 * canvas) and the starting window background draw the same file at this
 * same 148dp, centred, which is what makes the phases below one splash
 * instead of two.
 */
private val MARK_SIZE = 148.dp

// The one timeline, in milliseconds from the first Compose frame. The mark
// blooms and settles while the name arrives letter by letter and the slogan
// follows; the whole overlay then fades onto whatever the app opens with
// (Home, or the welcome flow on a first run).
private const val BLOOM_START_MS = 0L
private const val BLOOM_END_MS = 1_050L
private const val NAME_START_MS = 180L
private const val NAME_LETTER_STAGGER_MS = 34L
private const val NAME_LETTER_MS = 320L
private const val SLOGAN_START_MS = 780L
private const val SLOGAN_MS = 380L
private const val FADE_START_MS = 1_500L
private const val FADE_MS = 400L

/**
 * The most timeline one frame may advance, however long that frame took.
 *
 * The host composes the whole app underneath this overlay on the frame
 * after the first, and on a cold launch that composition can hold the main
 * thread for longer than this entire splash. A timeline read straight off
 * the frame clock therefore jumped from the first frame to past the end
 * while no frame could be drawn: the listener saw the system phase's
 * static mark, then Home, and the bloom, name and slogan never played at
 * all. Capping each frame's contribution makes a blocked frame cost this
 * much splash time and no more, so the animation resumes where it left
 * off and is actually seen. Ordinary frames at any refresh rate are far
 * under the cap and are unaffected.
 */
private const val MAX_FRAME_MS = 50L
private const val TOTAL_MS = FADE_START_MS + FADE_MS

// With reduce animation on there is no bloom, no stagger and no rise: the
// complete splash rests briefly and fades, nothing else.
private const val REDUCED_REST_MS = 320L
private const val REDUCED_FADE_MS = 200L

// Cormorant Garamond, the elegant serif closest to the GitHub banner
// lettering, under the SIL Open Font License (see
// assets/OFL-CormorantGaramond.txt). The name is set bold in it and the
// slogan regular, exactly as the banner sets the two lines.
private val SplashSerif = FontFamily(
    Font(R.font.cormorant_garamond_regular, FontWeight.W400),
    Font(R.font.cormorant_garamond_bold, FontWeight.W700),
)

/** Smooth 0..1 progress of [elapsedMs] through the window [startMs]..[endMs]. */
private fun progress(elapsedMs: Long, startMs: Long, endMs: Long): Float {
    if (elapsedMs <= startMs) return 0f
    if (elapsedMs >= endMs) return 1f
    val t = (elapsedMs - startMs).toFloat() / (endMs - startMs).toFloat()
    // Smootherstep: neither end of the motion shows as a kink.
    return t * t * t * (t * (t * 6f - 15f) + 10f)
}

/**
 * The launch splash: one stage, animated from the frame the system left.
 *
 * The Android 12+ system splash (and, before it, the starting window) shows
 * the original line lily centred on plain white by day or AMOLED black by
 * night. [darkTheme] here is therefore the *system* appearance, never the
 * in-app theme choice: the app defaults to dark while the phone may be in
 * light mode, and keying this overlay to the app theme made the system
 * phase a white splash with a black lily for as long as the first frame
 * took, then a black splash with a white lily after it, two splashes in a
 * row. The colours below are likewise the splash's own plain black and
 * white, not the theme's, so they match the system phase exactly whatever
 * the app theme is set to; the fade at the end carries the eye from the
 * splash's appearance to Home's.
 *
 * This overlay's first frame is that same frame: the same original file, at
 * full opacity, at the same size, in the same centre, on the same
 * background, with the name and slogan already laid out under the mark at
 * zero opacity so nothing reflows as they arrive. The animation is a
 * continuation of the system phase, never a second splash starting over:
 * the mark blooms a touch and settles back to exactly the size and centre
 * the system left it at, the name fades in letter by letter in bold, the
 * slogan follows in regular, and the whole overlay fades onto the app. A
 * tap skips it at any point. With reduce animation on the complete splash
 * is simply there from the first frame, rests briefly and fades. The host
 * keeps the shown state saveable, the activity handles rotation itself, and
 * the accumulated timeline below is saveable, so turning the phone neither
 * replays nor restarts it. The window background behind all of this is the
 * plain splash colour with no mark of its own (see
 * res/drawable/splash_window_background.xml), so there is no static stage
 * left to show through before, between or after the animated one. The name
 * and slogan are the brand itself, so they need no translation.
 */
@Composable
fun SplashAnimation(
    darkTheme: Boolean,
    reduceAnimation: Boolean,
    onFinish: () -> Unit,
) {
    var finished by remember { mutableStateOf(false) }
    // The accumulated timeline itself is saveable, so a recreation mid
    // splash (a day/night flip, a font-scale change) resumes where it
    // stood instead of replaying or, as a saved frame-clock start did,
    // jumping straight to the end. Rotation is handled by the activity
    // and never recreates this at all.
    var elapsedMs by rememberSaveable { mutableLongStateOf(0L) }
    var lastFrameNanos by remember { mutableLongStateOf(0L) }

    // Reduce motion is the in-app switch or the system's animator scale
    // at zero, whichever the listener set.
    val context = LocalContext.current
    val systemAnimationsOff = remember(context) {
        runCatching {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
    val reduceMotion = reduceAnimation || systemAnimationsOff

    fun finish() {
        if (!finished) {
            finished = true
            onFinish()
        }
    }

    LaunchedEffect(reduceMotion) {
        val totalMs = if (reduceMotion) REDUCED_REST_MS + REDUCED_FADE_MS else TOTAL_MS
        lastFrameNanos = 0L
        while (!finished) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != 0L) {
                    val deltaMs = (frameNanos - lastFrameNanos) / 1_000_000L
                    elapsedMs += deltaMs.coerceIn(0L, MAX_FRAME_MS)
                }
                lastFrameNanos = frameNanos
            }
            if (elapsedMs >= totalMs) break
        }
        finish()
    }

    val background = if (darkTheme) Color.Black else Color.White
    val foreground = if (darkTheme) Color.White else Color.Black

    val overlayAlpha = if (reduceMotion) {
        1f - progress(elapsedMs, REDUCED_REST_MS, REDUCED_REST_MS + REDUCED_FADE_MS)
    } else {
        1f - progress(elapsedMs, FADE_START_MS, TOTAL_MS)
    }
    // A gentle swell that returns to exactly 1: the mark opens like a bloom
    // and settles where the system phase left it, so neither end of the
    // splash shows a jump in its size.
    val bloom = if (reduceMotion) {
        0f
    } else {
        sin(PI * progress(elapsedMs, BLOOM_START_MS, BLOOM_END_MS)).toFloat()
    }
    val markScale = 1f + 0.09f * bloom
    val sloganAlpha = if (reduceMotion) {
        1f
    } else {
        progress(elapsedMs, SLOGAN_START_MS, SLOGAN_START_MS + SLOGAN_MS)
    }
    // The name, letter by letter, in one text so its layout and kerning are
    // the finished word's from the first frame; only the letters' opacity
    // travels. The space takes its turn like any other character, which
    // keeps the two words' timing even.
    val name = buildAnnotatedString {
        APP_NAME.forEachIndexed { index, letter ->
            val alpha = if (reduceMotion) {
                1f
            } else {
                val start = NAME_START_MS + index * NAME_LETTER_STAGGER_MS
                progress(elapsedMs, start, start + NAME_LETTER_MS)
            }
            withStyle(SpanStyle(color = foreground.copy(alpha = alpha))) {
                append(letter)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha }
            .background(background)
            .pointerInput(Unit) { detectTapGestures { finish() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .clearAndSetSemantics {
                    contentDescription = "$APP_NAME. $APP_SLOGAN"
                }
                // Placed, not offset after the fact, so the very first frame
                // is already right: the column sits low enough that the
                // mark's centre is the screen's centre, exactly where the
                // system splash left it, and it stays there for the whole
                // splash. Measured from the column itself, so a larger font
                // scale, which makes the words taller, still starts from
                // the same centre.
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val drop = (placeable.height - MARK_SIZE.roundToPx()) / 2f
                    layout(placeable.width, placeable.height) {
                        placeable.placeRelative(0, drop.roundToInt())
                    }
                },
        ) {
            Image(
                painter = painterResource(
                    if (darkTheme) R.drawable.ic_lily_white else R.drawable.ic_lily_black,
                ),
                contentDescription = null,
                modifier = Modifier
                    .size(MARK_SIZE)
                    .graphicsLayer {
                        scaleX = markScale
                        scaleY = markScale
                    },
            )
            Spacer(Modifier.height(28.dp))
            Text(
                text = name,
                fontFamily = SplashSerif,
                fontSize = 38.sp,
                fontWeight = FontWeight.W700,
                color = foreground,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = APP_SLOGAN,
                fontFamily = SplashSerif,
                fontSize = 19.sp,
                fontWeight = FontWeight.W400,
                color = foreground.copy(alpha = sloganAlpha),
                // Rises the last few pixels as it fades in; the space it
                // rises into is already reserved, so nothing below moves.
                modifier = Modifier.offset {
                    IntOffset(0, ((1f - sloganAlpha) * 8.dp.toPx()).roundToInt())
                },
            )
        }
    }
}
