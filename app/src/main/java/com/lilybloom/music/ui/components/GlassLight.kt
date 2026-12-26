package com.lilybloom.music.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.rememberIsForeground
import com.lilybloom.music.ui.components.backdrop.BackdropEffectScope
import com.lilybloom.music.ui.components.backdrop.SharedBlurSpec
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.lilybloom.music.ui.components.backdrop.drawBackdrop
import com.lilybloom.music.ui.components.backdrop.effects.blur
import com.lilybloom.music.ui.components.backdrop.effects.colorControls
import com.lilybloom.music.ui.components.backdrop.effects.qwea0Lens
import com.lilybloom.music.ui.components.backdrop.highlight.Highlight
import com.lilybloom.music.ui.components.backdrop.highlight.HighlightElement
import com.lilybloom.music.ui.components.backdrop.highlight.HighlightStyle
import com.lilybloom.music.ui.components.backdrop.internal.ShapeProvider
import com.lilybloom.music.ui.components.backdrop.shadow.Shadow
import androidx.compose.ui.unit.dp
import kotlin.math.atan2
import kotlin.math.sqrt

/** QWEA0 gravity light, refcounted with glass surfaces. */
internal object GlassLight : SensorEventListener {
    var dir by mutableStateOf(Offset(0.866f, 0.5f))
        private set
    private var surfaces = 0
    private val tiltFilter = GlassTiltFilter()
    private var manager: SensorManager? = null
    private var displayManager: DisplayManager? = null
    private var displayId = 0
    private var rotation = Surface.ROTATION_0
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
        override fun onDisplayChanged(id: Int) {
            if (id != displayId) return
            rotation = displayManager?.getDisplay(id)?.rotation
                ?: Surface.ROTATION_0
        }
    }
    fun entered(context: Context) {
        rotation = context.display?.rotation ?: Surface.ROTATION_0
        if (++surfaces != 1) return
        displayId = context.display?.displayId ?: 0
        displayManager = context.applicationContext
            .getSystemService(DisplayManager::class.java)
        displayManager?.registerDisplayListener(
            displayListener,
            Handler(Looper.getMainLooper()),
        )
        val sm = context.applicationContext
            .getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        manager = sm
        // Sample fast, publish slow: the filter throttles direction
        // updates to ~30Hz (20Hz at the governor floor), so the sensor
        // rate no longer sets the tilt lag and effect rebuilds stay
        // bounded while the phone moves.
        sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }
    fun left() {
        if (--surfaces <= 0) {
            surfaces = 0
            manager?.unregisterListener(this)
            manager = null
            displayManager?.unregisterDisplayListener(displayListener)
            displayManager = null
        }
    }
    override fun onSensorChanged(event: SensorEvent) {
        val gx = event.values[0]; val gy = event.values[1]
        val (ux, uy) = when (rotation) {
            Surface.ROTATION_90 -> -gy to gx
            Surface.ROTATION_180 -> -gx to -gy
            Surface.ROTATION_270 -> gy to -gx
            else -> gx to gy
        }
        val planar = sqrt(ux * ux + uy * uy)
        var tx = 0.866f; var ty = 0.5f
        if (planar > 0.5f) {
            val tilt = (planar / SensorManager.GRAVITY_EARTH).coerceIn(0f, 1f)
            tx = (-ux / planar) * tilt + 0.866f * (1f - tilt)
            ty = (uy / planar) * tilt + 0.5f * (1f - tilt)
        }
        val len = sqrt(tx * tx + ty * ty).coerceAtLeast(1e-4f)
        val publishIntervalMs = when (GlassGovernor.quality) {
            0 -> 50L
            1 -> 40L
            else -> 33L
        }
        tiltFilter.onSample(
            targetX = tx / len,
            targetY = ty / len,
            nowMs = event.timestamp / 1_000_000L,
            minPublishIntervalMs = publishIntervalMs,
        )?.let { dir = it }
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
