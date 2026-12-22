package com.lilybloom.music.ui.theme

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable

/** Draws just the status bar glyphs dark or light. */
@Composable
expect fun StatusBarIcons(dark: Boolean)

/** Takes the status bar off the window this is composed in while [hidden]. */
@Composable
expect fun HideStatusBar(hidden: Boolean)

/** Takes both system bars off the window while [hidden], for a video playing full screen. */
@Composable
expect fun HideSystemBars(hidden: Boolean)

/** The status bar's insets whether it is showing or not. */
@Composable
expect fun stableStatusBarInsets(): WindowInsets
