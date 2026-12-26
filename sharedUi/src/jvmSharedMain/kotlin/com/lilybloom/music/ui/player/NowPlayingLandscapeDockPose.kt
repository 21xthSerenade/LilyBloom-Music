package com.lilybloom.music.ui.player

import androidx.compose.ui.unit.offset
import com.lilybloom.music.sharedui.resources.*
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.lerp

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

