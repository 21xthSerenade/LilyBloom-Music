package com.lilybloom.music.ui.player

import androidx.compose.ui.unit.offset
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import com.lilybloom.music.sharedui.resources.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.data.model.Song
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import androidx.compose.runtime.MutableState

internal fun landscapeDockPose(dock: PlayerDock?, dockT: () -> Float, dockFrame: DockFrame): LandscapeDockPose? {
    if (dock == null) return null
    val t = dockT()
    val mini = dock.miniArtOnScreen() ?: return null
    val anchor = dockFrame.anchor ?: return null
    val host = dockFrame.host?.takeIf { it.isAttached } ?: return null
    val sleeve = dockFrame.landscapeArt?.takeIf { it.isAttached } ?: return null
    val offset = (dock.offset() ?: return null).toInt().toFloat()
    val travel = dock.sheetTravel.takeIf { it > 0f } ?: return null
    if (sleeve.size.width <= 0) return null
    val open = Rect(
        offset = anchor + host.localPositionOf(sleeve, Offset.Zero),
        size = Size(sleeve.size.width.toFloat(), sleeve.size.height.toFloat()),
    )
    val ride = ((mini.top - open.top) / travel).coerceIn(0f, 1f)
    val rect = lerp(mini, open.translate(0f, offset * ride), t)
    return LandscapeDockPose(
        left = rect.left - anchor.x,
        top = rect.top - anchor.y - offset,
        scale = rect.width / open.width,
    )
}

