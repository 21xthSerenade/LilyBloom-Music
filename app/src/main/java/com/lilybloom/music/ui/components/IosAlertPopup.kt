package com.lilybloom.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * The app's popup rule, in one place: a new feature popup is the same
 * elegant card as the updater alert and the three-dot menu — centred,
 * hairline rules, full-width [AlertAction] rows — never a stock Android
 * AlertDialog.
 *
 * This is the window form, for popups raised from inside a scrolling
 * page or another window where the in-tree [AlertScaffold] overlay
 * cannot cover the screen (a settings section, the poster studio).
 * The card metrics and actions are the updater's own; only the host
 * differs, and a window cannot sample the app's haze, so the card
 * takes the plain surface the reduced-blur setting uses. Surfaces
 * raised at the app root keep using [AlertScaffold] directly.
 */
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
                        Modifier.fillMaxWidth(widthFraction)
                    } else {
                        Modifier.width(ALERT_WIDTH)
                    },
                )
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    width = 0.5.dp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                    shape = shape,
                ),
            content = content,
        )
    }
}
