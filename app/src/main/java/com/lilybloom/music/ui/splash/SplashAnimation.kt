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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SplashEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private const val APP_NAME = "LilyBloom Music"

/**
 * Animated launch splash, drawn over the already-composing app so it never
 * delays loading: the lily blooms open through an expanding circular reveal
 * while it settles from a slight scale, the app name fades in letter by
 * letter, then the whole overlay fades away onto Home. A tap skips it at
 * any point, and with reduce animation on it is a brief static mark.
 * The name is the brand itself, so it needs no translation.
 */
@Composable
fun SplashAnimation(
    darkTheme: Boolean,
    reduceAnimation: Boolean,
    onFinish: () -> Unit,
) {
    val reveal = remember { Animatable(0f) }
    val nameProgress = remember { Animatable(0f) }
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
            reveal.snapTo(1f)
            nameProgress.snapTo(1f)
            delay(300)
            overlayAlpha.animateTo(0f, tween(200))
            finish()
            return@LaunchedEffect
        }
        launch {
            reveal.animateTo(1f, tween(durationMillis = 750, easing = SplashEasing))
        }
        delay(380)
        nameProgress.animateTo(1f, tween(durationMillis = 650, easing = SplashEasing))
        delay(420)
        overlayAlpha.animateTo(0f, tween(durationMillis = 380, easing = SplashEasing))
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
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val progress = reveal.value
            Image(
                painter = painterResource(
                    if (darkTheme) R.drawable.ic_lily_white else R.drawable.ic_lily_black,
                ),
                contentDescription = null,
                modifier = Modifier
                    .size(148.dp)
                    .graphicsLayer {
                        alpha = progress
                        val scale = 0.82f + 0.18f * progress
                        scaleX = scale
                        scaleY = scale
                    }
                    .drawWithContent {
                        // Bloom reveal: the mark is uncovered by a circle
                        // growing from its centre, so it appears drawn in
                        // stages rather than simply fading.
                        val radius = size.maxDimension * 0.72f * progress
                        val path = Path().apply {
                            addOval(
                                androidx.compose.ui.geometry.Rect(
                                    center = Offset(size.width / 2f, size.height / 2f),
                                    radius = radius,
                                ),
                            )
                        }
                        clipPath(path) { this@drawWithContent.drawContent() }
                    },
            )
            Spacer(Modifier.height(28.dp))
            // The name arrives letter by letter under the mark.
            androidx.compose.foundation.layout.Row {
                APP_NAME.forEachIndexed { index, char ->
                    val start = index.toFloat() / APP_NAME.length
                    val letterAlpha = ((nameProgress.value - start) * APP_NAME.length)
                        .coerceIn(0f, 1f)
                    Text(
                        text = char.toString(),
                        fontSize = 30.sp,
                        fontWeight = FontWeight.W700,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.graphicsLayer {
                            alpha = letterAlpha
                            translationY = (1f - letterAlpha) * 14f
                        },
                    )
                }
            }
        }
    }
}
