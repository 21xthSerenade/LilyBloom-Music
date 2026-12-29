package com.lilybloom.music.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings

/** The app's popup rule, in one place: a new feature popup is the same elegant card as the. */
@Composable
fun IosAlertPopup(
    onDismiss: () -> Unit,
    /** Fraction of the window width; the updater alert's narrow card by default. */
    widthFraction: Float? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(ALERT_CORNER)
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .iosPopupEntrance(reduceAnimation)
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

/** Material-shaped alert content on the shared iOS popup motion. */
@Composable
fun IosAlertDialog(
    onDismissRequest: () -> Unit,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    containerColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surface,
) {
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .iosPopupEntrance(reduceAnimation)
                .widthIn(max = 420.dp)
                .fillMaxWidth(0.88f)
                .lightweightLiquidGlass(
                    shape = RoundedCornerShape(28.dp),
                    fallbackColor = containerColor,
                    glassAlpha = 0.96f,
                )
                .padding(24.dp),
        ) {
            CompositionLocalProvider(
                LocalContentColor provides MaterialTheme.colorScheme.onSurface,
            ) {
                if (title != null) {
                    androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.titleLarge) {
                        title()
                    }
                }
                if (text != null) {
                    androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 8.dp))
                    androidx.compose.foundation.layout.Box(
                        Modifier.widthIn(max = 420.dp),
                    ) {
                        androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                            text()
                        }
                    }
                }
                androidx.compose.foundation.layout.Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 20.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    dismissButton?.invoke()
                    confirmButton()
                }
            }
        }
    }
}
