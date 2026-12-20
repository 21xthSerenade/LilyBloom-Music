package com.lilybloom.music.lockscreen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.screens.SettingsGroup
import com.lilybloom.music.ui.screens.SettingsRow
import com.lilybloom.music.widget.MediaWidget

/** Ambient display switch on the Appearance page, beside Dynamic Island. */
@Composable
internal fun AmbientSettingsSection() {
    val context = LocalContext.current
    remember(context) { AmbientPreferences.isEnabled(context) }
    val enabled by AmbientPreferences.enabled.collectAsStateWithLifecycle()
    SettingsGroup {
        SettingsRow(
            icon = SfIcons.Clock,
            title = stringResource(R.string.ambient_display),
            subtitle = stringResource(R.string.ambient_display_subtitle),
            trailing = {
                IosSwitch(
                    checked = enabled,
                    onCheckedChange = { setAmbient(context, it) },
                )
            },
            onClick = { setAmbient(context, !enabled) },
        )
    }
}

/**
 * The switch and the widgets move together. Without the refresh the
 * ambient button kept whatever visibility it last drew until the next
 * track change, so switching ambient on appeared to do nothing — the
 * button simply was not there to tap.
 */
private fun setAmbient(context: android.content.Context, value: Boolean) {
    AmbientPreferences.setEnabled(context, value)
    MediaWidget.refresh(context)
}
