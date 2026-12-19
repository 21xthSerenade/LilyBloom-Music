package com.lilybloom.music.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import kotlin.math.roundToInt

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
 * The launch splash: one stage, complete from its first Compose frame.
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
 * The mark never moves: it stays centred at [MARK_SIZE], exactly where the
 * system phase left it, with the name in bold and the slogan in regular
 * already under it at full opacity in the first frame. Nothing rises,
 * swells, staggers in letter by letter or fades out and back, so there is
 * no second splash starting over, no blank beat, no blink and no jump in
 * the mark's size or position at the hand-off. The whole splash simply
 * rests briefly, then fades onto Home. A tap skips it at any point; with
 * reduce animation on the rest and the fade are shorter and nothing else
 * changes, because nothing here moves in the first place. The host keeps
 * the shown state saveable and the activity handles rotation itself, so
 * turning the phone neither replays nor restarts it. The name and slogan
 * are the brand itself, so they need no translation.
 */
@Composable
fun SplashAnimation(
    darkTheme: Boolean,
    reduceAnimation: Boolean,
    onFinish: () -> Unit,
) {
    val overlayAlpha = remember { Animatable(1f) }
    var finished by remember { mutableStateOf(false) }

    fun finish() {
        if (!finished) {
            finished = true
            onFinish()
        }
    }

    LaunchedEffect(Unit) {
        delay(if (reduceAnimation) 300 else 650)
        overlayAlpha.animateTo(
            0f,
            tween(durationMillis = if (reduceAnimation) 200 else 350, easing = SplashEasing),
        )
        finish()
    }

    val background = if (darkTheme) Color.Black else Color.White
    val foreground = if (darkTheme) Color.White else Color.Black

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha.value }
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
                modifier = Modifier.size(MARK_SIZE),
            )
            Spacer(Modifier.height(28.dp))
            Text(
                text = APP_NAME,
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
                color = foreground,
            )
        }
    }
}
