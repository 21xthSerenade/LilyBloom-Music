package com.lilybloom.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object SliderDragDebug {
    val lines = mutableStateListOf<String>()
    fun log(line: String) {
        lines.add(line)
        while (lines.size > 8) lines.removeAt(0)
    }
}

@Composable
fun SliderDragDebugOverlay(modifier: Modifier = Modifier) {
    if (SliderDragDebug.lines.isEmpty()) return
    val clipboard = LocalClipboardManager.current
    Box(
        modifier
            .padding(12.dp)
            .clickable { clipboard.setText(AnnotatedString(SliderDragDebug.lines.joinToString("\n"))) }
            .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
            .padding(10.dp),
    ) {
        Column {
            SliderDragDebug.lines.forEach { line ->
                Text(line, color = Color.White, fontSize = 11.sp)
            }
        }
    }
}
