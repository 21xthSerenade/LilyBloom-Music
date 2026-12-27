package com.lilybloom.music.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** The app's popup rule, in one place: a new feature popup is the same elegant card as the. */
@Composable
fun IosAlertPopup(
    onDismiss: () -> Unit,
    /** Fraction of the window width; the updater alert's narrow card by default. */
    widthFraction: Float? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(ALERT_CORNER)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .then(
                    if (widthFraction != null) {
                        Modifier.widthIn(max = 560.dp).fillMaxWidth(widthFraction)
                    } else {
                        Modifier.width(ALERT_WIDTH)
                    },
                )
                .lightweightLiquidGlass(
                    shape = shape,
                    fallbackColor = MaterialTheme.colorScheme.surface,
                    glassAlpha = 0.96f,
                ),
        ) {
            // Opaque like the updater card: content colour is the
            // theme's onSurface, never a default black on dark glass.
            CompositionLocalProvider(
                LocalContentColor provides MaterialTheme.colorScheme.onSurface,
            ) {
                content()
            }
        }
    }
}
