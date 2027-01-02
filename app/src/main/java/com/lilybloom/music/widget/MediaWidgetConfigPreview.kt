package com.lilybloom.music.widget

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Precision
import com.lilybloom.music.R
import com.lilybloom.music.data.model.CARD_ART_PX
import com.lilybloom.music.data.model.artworkAt

// ---- preview ----

/** The widget as it will sit on the home screen. */
@Composable
internal fun WidgetPreview(
    config: MediaWidgetConfig,
    snapshot: MediaWidgetSnapshot,
    pill: Boolean,
    palette: ConfigPalette,
) {
    val height by animateDpAsState(
        targetValue = when {
            pill -> 104.dp
            config.variant == WidgetVariant.COMPACT -> 132.dp
            config.variant == WidgetVariant.LARGE -> 228.dp
            else -> 186.dp
        },
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 320f),
        label = "previewHeight",
    )
    val effectiveDark = when {
        config.style == WidgetStyle.POSTER || config.style == WidgetStyle.AMBIENT ||
            config.style == WidgetStyle.VINYL -> true
        config.glass == WidgetGlass.DARK -> true
        config.glass == WidgetGlass.LIGHT -> false
        else -> palette.dark
    }
    val previewInk = if (effectiveDark) Color.White else Color(0xFF111318)
    val bandFill by animateColorAsState(
        targetValue = when {
            config.style == WidgetStyle.POSTER || config.style == WidgetStyle.AMBIENT ||
                config.style == WidgetStyle.ARTWORK || config.style == WidgetStyle.MINIMAL ->
                Color.Transparent
            config.style == WidgetStyle.LIQUID_GLASS ->
                if (effectiveDark) Color.White.copy(alpha = 0.20f)
                else Color.White.copy(alpha = 0.55f)
            config.glass == WidgetGlass.CLEAR -> Color.Transparent
            else -> if (effectiveDark) {
                Color.Black.copy(alpha = 0.38f)
            } else {
                Color.White.copy(alpha = 0.42f)
            }
        },
        animationSpec = tween(320),
        label = "previewBand",
    )
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .shadow(
                elevation = 24.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.28f),
                spotColor = Color.Black.copy(alpha = 0.28f),
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    if (palette.dark) {
                        listOf(Color(0xFF262A35), Color(0xFF14161D))
                    } else {
                        listOf(Color(0xFFDDE3EF), Color(0xFFB9C2D6))
                    },
                ),
            )
            .border(0.5.dp, Color.White.copy(alpha = 0.22f), shape),
    ) {
        val artwork = snapshot.artworkUrl
        if (config.style != WidgetStyle.MINIMAL && !artwork.isNullOrBlank()) {
            val context = androidx.compose.ui.platform.LocalContext.current
            val request = remember(artwork) {
                ImageRequest.Builder(context)
                    .data(artwork.artworkAt(CARD_ART_PX) ?: artwork)
                    .size(CARD_ART_PX)
                    .precision(Precision.EXACT)
                    .allowHardware(true)
                    .build()
            }
            if (config.style == WidgetStyle.VINYL) {
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 0.45f },
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 16.dp)
                        .size(92.dp)
                        .shadow(14.dp, CircleShape)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0xFF3A3A42),
                                    Color(0xFF0B0B0E),
                                    Color(0xFF26262E),
                                ),
                            ),
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = request,
                        contentDescription = stringResource(R.string.widget_artwork),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(64.4.dp)
                            .clip(CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape),
                    )
                    Box(
                        modifier = Modifier
                            .size(9.2.dp)
                            .clip(CircleShape)
                            .background(Color.Black)
                            .border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape),
                    )
                }
            } else {
                AsyncImage(
                    model = request,
                    contentDescription = stringResource(R.string.widget_artwork),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = when (config.style) {
                                WidgetStyle.AMBIENT -> 0.26f
                                WidgetStyle.LIQUID_GLASS -> 0.55f
                                else -> 1f
                            }
                        },
                )
                val wash = when (config.style) {
                    WidgetStyle.POSTER -> Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
                    )
                    WidgetStyle.AMBIENT -> Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.92f)),
                    )
                    WidgetStyle.LIQUID_GLASS -> Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.28f),
                            Color.White.copy(alpha = 0.10f),
                        ),
                    )
                    WidgetStyle.ARTWORK -> Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.28f)),
                    )
                    else -> Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Transparent),
                    )
                }
                Box(Modifier.fillMaxSize().background(wash))
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(bandFill)
                .then(
                    if (config.glass == WidgetGlass.CLEAR ||
                        config.style == WidgetStyle.POSTER ||
                        config.style == WidgetStyle.AMBIENT ||
                        config.style == WidgetStyle.ARTWORK ||
                        config.style == WidgetStyle.MINIMAL
                    ) {
                        Modifier
                    } else {
                        Modifier.border(
                            width = 0.5.dp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.38f),
                                    Color.White.copy(alpha = 0.05f),
                                ),
                            ),
                            shape = RoundedCornerShape(0.dp),
                        )
                    },
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = if (config.style == WidgetStyle.POSTER) {
                Alignment.Start
            } else {
                Alignment.CenterHorizontally
            },
        ) {
            Text(
                text = if (snapshot.hasTrack) {
                    snapshot.title
                } else {
                    stringResource(R.string.widget_preview_title)
                },
                color = previewInk,
                fontSize = when (config.style) {
                    WidgetStyle.POSTER -> 21.sp
                    WidgetStyle.AMBIENT, WidgetStyle.MINIMAL -> 15.sp
                    else -> 16.sp
                },
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            AnimatedVisibility(
                visible = config.showLyrics && config.style != WidgetStyle.POSTER,
            ) {
                Text(
                    text = snapshot.lyricLine.takeIf { it.isNotBlank() }
                        ?.let { "♪ $it" }
                        ?: stringResource(R.string.widget_preview_artist),
                    color = previewInk.copy(alpha = 0.78f),
                    fontSize = if (config.style == WidgetStyle.AMBIENT) 15.sp else 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
            Row(
                modifier = Modifier.padding(top = 5.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val bare = config.style == WidgetStyle.POSTER ||
                    config.style == WidgetStyle.AMBIENT
                if (config.showLike && !bare) PreviewIcon(R.drawable.ic_widget_star, previewInk)
                PreviewIcon(R.drawable.ic_widget_previous, previewInk)
                PreviewIcon(
                    MediaWidgetSnapshot.toggleIconRes(snapshot.isPlaying),
                    previewInk,
                    large = true,
                )
                PreviewIcon(R.drawable.ic_widget_next, previewInk)
                if (config.showShuffle && !bare) PreviewIcon(R.drawable.ic_widget_shuffle, previewInk)
                if (config.showAmbient && !bare) PreviewIcon(R.drawable.ic_widget_ambient, previewInk)
            }
        }
    }
}

@Composable
private fun PreviewIcon(res: Int, tint: Color, large: Boolean = false) {
    Image(
        painter = painterResource(res),
        contentDescription = null,
        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(tint),
        modifier = Modifier
            .size(if (large) 46.dp else 38.dp)
            .padding(if (large) 8.dp else 9.dp),
    )
}
