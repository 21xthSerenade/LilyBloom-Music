package com.lilybloom.music.ui.poster

import android.net.Uri
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal fun parseDurationSeconds(durationText: String?): Int? {
    val parts = durationText?.split(':')?.map { it.toIntOrNull() ?: return null } ?: return null
    return when (parts.size) {
        2 -> parts[0] * 60 + parts[1]
        3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        else -> null
    }
}

internal fun formatClock(seconds: Float): String {
    val total = seconds.roundToInt().coerceAtLeast(0)
    return if (total >= 3600) {
        "%d:%02d:%02d".format(total / 3600, (total % 3600) / 60, total % 60)
    } else {
        "%d:%02d".format(total / 60, total % 60)
    }
}

/** The frame's two heights at [ratio]: large at the top of the scroll. */
internal fun posterPreviewHeights(
    configuration: android.content.res.Configuration,
    ratio: PosterRatio,
): Pair<Float, Float> {
    val screenHeight = configuration.screenHeightDp.toFloat()
    val availableWidth = (configuration.screenWidthDp - 36).coerceAtLeast(1).toFloat()
    val heightByWidth = availableWidth * ratio.heightRatio / ratio.widthRatio
    val expanded = minOf(screenHeight * 0.58f, heightByWidth)
    val collapsed = minOf(screenHeight * 0.30f, heightByWidth, expanded)
    return expanded to collapsed
}

/** The preview pinned over the controls, the lyric video studio's shape with the travel. */
@Composable
internal fun StickyPosterPreview(
    tab: PosterTab,
    controlsScroll: ScrollState,
    renderer: PosterRenderer,
    sceneVersion: State<Int>,
    ratio: PosterRatio,
    videoUri: Uri?,
    cutting: Boolean,
    cardTransforms: State<Map<String, PosterCardTransform>>,
    onCardTransform: (String, PosterCardTransform) -> Unit,
    personShift: State<Float>,
    personSize: State<Float>,
    onPersonChange: (Float, Float) -> Unit,
    splitPhotoScale: State<Float>,
    splitPhotoOffsetX: State<Float>,
    splitPhotoOffsetY: State<Float>,
    onSplitPhotoChange: (Float, Float, Float) -> Unit,
    activeCardId: State<String?>,
    onActiveCardChange: (String?) -> Unit,
    onPreviewScroll: (Float) -> Unit,
) {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val (expandedHeight, collapsedHeight) = posterPreviewHeights(configuration, ratio)
    val shrinkDistanceDp = (expandedHeight - collapsedHeight).coerceAtLeast(0f)
    val shrinkDistancePx = with(density) { shrinkDistanceDp.dp.toPx() }
    val previewHeight by remember(expandedHeight, collapsedHeight, shrinkDistancePx) {
        derivedStateOf {
            val fraction = if (shrinkDistancePx > 0f) {
                (controlsScroll.value / shrinkDistancePx).coerceIn(0f, 1f)
            } else {
                0f
            }
            val height = expandedHeight - shrinkDistanceDp * fraction
            (height * 2f).roundToInt() / 2f
        }
    }
    val previewWidth = previewHeight * ratio.widthRatio / ratio.heightRatio
    val expandedWidth = expandedHeight * ratio.widthRatio / ratio.heightRatio
    val bitmapShortSidePx = remember(expandedWidth, expandedHeight, density.density) {
        (minOf(expandedWidth, expandedHeight) * density.density)
            .roundToInt().coerceIn(360, 720)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        PosterPreview(
            renderer = renderer,
            sceneVersion = sceneVersion,
            ratio = ratio,
            videoUri = videoUri,
            cutting = cutting,
            cardTransforms = cardTransforms,
            onCardTransform = onCardTransform,
            personShift = personShift,
            personSize = personSize,
            onPersonChange = onPersonChange,
            splitPhotoScale = splitPhotoScale,
            splitPhotoOffsetX = splitPhotoOffsetX,
            splitPhotoOffsetY = splitPhotoOffsetY,
            onSplitPhotoChange = onSplitPhotoChange,
            activeCardId = activeCardId,
            onActiveCardChange = onActiveCardChange,
            previewWidthDp = previewWidth,
            previewHeightDp = previewHeight,
            bitmapShortSidePx = bitmapShortSidePx,
            lockPerson = tab != PosterTab.PHOTO,
            lockCards = tab != PosterTab.CARD_STYLE,
            onPreviewScroll = onPreviewScroll,
        )
    }
}
