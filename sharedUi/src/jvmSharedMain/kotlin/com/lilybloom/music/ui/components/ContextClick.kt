package com.lilybloom.music.ui.components

import androidx.compose.ui.Modifier

/** The secondary button, for whatever a long press opens. */
expect fun Modifier.contextClick(onClick: (() -> Unit)?): Modifier
