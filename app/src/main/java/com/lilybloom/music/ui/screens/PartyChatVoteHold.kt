package com.lilybloom.music.ui.screens

import androidx.compose.foundation.Image as ComposeImage
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.lilybloom.music.data.listentogether.PartyActivity

internal fun PartyActivity.voteHoldUntilMs(voteHoldEndMs: Long): Long =
    if (action == "voteSkip" &&
        voteHoldEndMs > 0L &&
        atMs >= voteHoldEndMs - 32_000L &&
        atMs <= voteHoldEndMs + 5_000L
    ) {
        voteHoldEndMs
    } else {
        0L
    }

