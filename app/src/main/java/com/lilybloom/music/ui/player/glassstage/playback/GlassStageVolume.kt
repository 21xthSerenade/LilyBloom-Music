package com.lilybloom.music.ui.player

import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lilybloom.music.ui.rememberIsForeground
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

@Composable
internal fun GlassStageVolume(ink: Color) {
    val context = LocalContext.current
    val audio = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    var level by remember {
        mutableFloatStateOf(
            audio?.let {
                val max = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                it.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
            } ?: 0.5f,
        )
    }
    var dragging by remember { mutableStateOf(false) }
    val foreground = rememberIsForeground()
    // No public stream-volume callback exists; poll only in foreground.
    LaunchedEffect(audio, foreground) {
        if (!foreground) return@LaunchedEffect
        while (isActive) {
            if (!dragging) {
                audio?.let {
                    val max = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    val next = it.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
                    if (next != level) level = next
                }
            }
            delay(500)
        }
    }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.VolumeDown, null, tint = ink, modifier = Modifier.size(18.dp))
        com.lilybloom.music.ui.components.prismalVolumeSliderRenderer(
            level,
            { value ->
                dragging = true
                level = value
                audio?.let {
                    val max = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    it.setStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        (value * max).roundToInt().coerceIn(0, max),
                        0,
                    )
                }
            },
            { dragging = false },
            ink,
            ink.copy(alpha = 0.30f),
            Modifier.weight(1f),
        )
        if (false) ThinSlider(
            value = level,
            onValueChange = { value ->
                dragging = true
                level = value
                audio?.let {
                    val max = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    it.setStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        (value * max).roundToInt().coerceIn(0, max),
                        0,
                    )
                }
            },
            onValueChangeFinished = { dragging = false },
            idleHeight = 10.dp,
            activeHeight = 10.dp,
            activeColor = ink.copy(alpha = 0.92f),
            inactiveColor = ink.copy(alpha = 0.30f),
            showThumb = false,
            modifier = Modifier.weight(1f),
        )
        Icon(Icons.Rounded.VolumeUp, null, tint = ink, modifier = Modifier.size(20.dp))
    }
}
