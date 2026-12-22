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

/** The mark's box, and so its drawn width: the original lily file is wider than it is tall. */
private val MARK_SIZE = 148.dp

private const val BLOOM_START_MS = 0L
private const val BLOOM_END_MS = 1_050L
private const val NAME_START_MS = 180L
private const val NAME_LETTER_STAGGER_MS = 34L
private const val NAME_LETTER_MS = 320L
private const val SLOGAN_START_MS = 780L
private const val SLOGAN_MS = 380L
private const val REVEAL_START_MS = 1_050L
private const val FADE_START_MS = 1_500L
private const val FADE_MS = 400L

/** The most timeline one frame may advance, however long that frame took. */
private const val MAX_FRAME_MS = 50L
private const val TOTAL_MS = FADE_START_MS + FADE_MS

private const val REDUCED_REST_MS = 320L
private const val REDUCED_FADE_MS = 200L

private val SplashSerif = FontFamily(
    Font(R.font.cormorant_garamond_regular, FontWeight.W400),
    Font(R.font.cormorant_garamond_bold, FontWeight.W700),
)

/** Smooth 0..1 progress of [elapsedMs] through the window [startMs]..[endMs]. */
private fun progress(elapsedMs: Long, startMs: Long, endMs: Long): Float {
    if (elapsedMs <= startMs) return 0f
    if (elapsedMs >= endMs) return 1f
    val t = (elapsedMs - startMs).toFloat() / (endMs - startMs).toFloat()
    return t * t * t * (t * (t * 6f - 15f) + 10f)
}

/** The launch splash: one stage, animated, and the only mark at launch. */
@Composable
fun SplashAnimation(
    darkTheme: Boolean,
    reduceAnimation: Boolean,
    onRevealStart: () -> Unit = {},
    onFinish: () -> Unit,
) {
    var finished by remember { mutableStateOf(false) }
    var revealStarted by rememberSaveable { mutableStateOf(false) }
    var elapsedMs by rememberSaveable { mutableLongStateOf(0L) }
    var lastFrameNanos by remember { mutableLongStateOf(0L) }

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

    fun startReveal() {
        if (!revealStarted) {
            revealStarted = true
            onRevealStart()
        }
    }

    fun finish() {
        startReveal()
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
            if (reduceMotion || elapsedMs >= REVEAL_START_MS) startReveal()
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
    val bloomProgress = progress(elapsedMs, BLOOM_START_MS, BLOOM_END_MS)
    val bloom = if (reduceMotion) {
        0f
    } else {
        sin(PI * bloomProgress).toFloat()
    }
    val markScale = if (reduceMotion) {
        1f
    } else {
        0.72f + 0.28f * bloomProgress + 0.07f * bloom
    }
    val markAlpha = if (reduceMotion) {
        1f
    } else {
        progress(elapsedMs, BLOOM_START_MS, 420L)
    }
    val sloganAlpha = if (reduceMotion) {
        1f
    } else {
        progress(elapsedMs, SLOGAN_START_MS, SLOGAN_START_MS + SLOGAN_MS)
    }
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
                        alpha = markAlpha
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
                modifier = Modifier.offset {
                    IntOffset(0, ((1f - sloganAlpha) * 8.dp.toPx()).roundToInt())
                },
            )
        }
    }
}
