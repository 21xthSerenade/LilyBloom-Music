package com.lilybloom.music.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.sin

private val SplashEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private const val APP_NAME = "LilyBloom Music"
private const val APP_SLOGAN = "Your sound in bloom"

/**
 * The mark's box, and so its drawn width: the original lily file is wider
 * than it is tall and fits inside this square. The system splash icon
 * (res/drawable/splash_lily.xml) and the starting window background draw the
 * same file at this same 148dp, centred, which is what makes the phases
 * below one splash instead of two.
 */
private val MARK_SIZE = 148.dp

// Cormorant Garamond, the elegant serif closest to the GitHub banner
// lettering, under the SIL Open Font License (see
// assets/OFL-CormorantGaramond.txt). The name is set bold in it and the
// slogan regular, exactly as the banner sets the two lines.
private val SplashSerif = FontFamily(
    Font(R.font.cormorant_garamond_regular, FontWeight.W400),
    Font(R.font.cormorant_garamond_bold, FontWeight.W700),
)

/**
 * Animated launch splash, drawn over the already-composing app so it never
 * delays loading.
 *
 * One splash in two phases, with the mark present from the very first frame.
 * The Android 12+ system splash (and, before it, the starting window) already
 * shows the original line lily, white on AMOLED black or black on white, at
 * [MARK_SIZE] in the centre of the screen. This overlay's first frame is that
 * same frame: the same file, full opacity, same size, same centre, on the
 * same background. From there the column rises smoothly to its resting place
 * while the mark swells a touch and settles, the app name fades in letter by
 * letter in bold Cormorant Garamond, the slogan follows under it in the
 * regular weight, then the whole overlay fades away onto Home. Nothing is
 * ever blank, clipped away or faded out and back in, so there is no black
 * beat, no blink and no jump in the mark's size or position at the hand-off.
 *
 * A tap skips it at any point. With reduce animation on, the mark stays
 * exactly where the system phase left it and the name and slogan are simply
 * there with it, briefly, before the fade: no rise, no swell, no jump. The
 * host keeps the shown state saveable and the activity handles rotation
 * itself, so turning the phone neither replays nor restarts it. The name and
 * slogan are the brand itself, so they need no translation.
 */
@Composable
fun SplashAnimation(
    darkTheme: Boolean,
    reduceAnimation: Boolean,
    onFinish: () -> Unit,
) {
    // 0 is the system phase's frame, mark centred; 1 is the resting column.
    val bloom = remember { Animatable(0f) }
    val nameProgress = remember { Animatable(0f) }
    val sloganProgress = remember { Animatable(0f) }
    val overlayAlpha = remember { Animatable(1f) }
    var finished by remember { mutableStateOf(false) }

    fun finish() {
        if (!finished) {
            finished = true
            onFinish()
        }
    }

    LaunchedEffect(Unit) {
        if (reduceAnimation) {
            // Bloom stays at 0: the mark does not move from where the system
            // splash left it, and the words are already in place under it.
            nameProgress.snapTo(1f)
            sloganProgress.snapTo(1f)
            delay(300)
            overlayAlpha.animateTo(0f, tween(200))
            finish()
            return@LaunchedEffect
        }
        launch {
            bloom.animateTo(1f, tween(durationMillis = 750, easing = SplashEasing))
        }
        delay(320)
        launch {
            delay(380)
            sloganProgress.animateTo(1f, tween(durationMillis = 450, easing = SplashEasing))
        }
        nameProgress.animateTo(1f, tween(durationMillis = 600, easing = SplashEasing))
        delay(300)
        overlayAlpha.animateTo(0f, tween(durationMillis = 350, easing = SplashEasing))
        finish()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha.value }
            .background(MaterialTheme.colorScheme.background)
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
                // is already right: at bloom 0 the column sits low enough
                // that the mark's centre is the screen's centre, exactly
                // where the system splash left it, and it rises from there
                // to the centred column as the bloom runs. Measured from the
                // column itself, so a larger font scale, which makes the
                // words taller, still starts from the same centre.
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val startDrop = (placeable.height - MARK_SIZE.roundToPx()) / 2f
                    val drop = startDrop * (1f - bloom.value)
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
                        // The bloom itself, now that the mark is already on
                        // screen: a slight swell and settle, starting and
                        // ending at exactly the system phase's size. Never
                        // an alpha or a clip, which would blank the mark the
                        // system phase just showed.
                        val swell = 1f + 0.03f * sin(bloom.value * Math.PI.toFloat())
                        scaleX = swell
                        scaleY = swell
                    },
            )
            Spacer(Modifier.height(28.dp))
            // The name arrives letter by letter under the mark.
            Row {
                APP_NAME.forEachIndexed { index, char ->
                    val start = index.toFloat() / APP_NAME.length
                    val letterAlpha = ((nameProgress.value - start) * APP_NAME.length)
                        .coerceIn(0f, 1f)
                    Text(
                        text = char.toString(),
                        fontFamily = SplashSerif,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.W700,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.graphicsLayer {
                            alpha = letterAlpha
                            translationY = (1f - letterAlpha) * 14f
                        },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = APP_SLOGAN,
                fontFamily = SplashSerif,
                fontSize = 19.sp,
                fontWeight = FontWeight.W400,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.graphicsLayer {
                    alpha = sloganProgress.value
                    translationY = (1f - sloganProgress.value) * 10f
                },
            )
        }
    }
}
