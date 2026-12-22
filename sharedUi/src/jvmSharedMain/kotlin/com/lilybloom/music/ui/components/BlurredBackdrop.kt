package com.lilybloom.music.ui.components

import androidx.compose.runtime.Composable

/** What to load for a release card's backdrop: the lower part of the cover at [url]. */
@Composable
expect fun rememberBlurredBackdrop(url: String?): Any?
