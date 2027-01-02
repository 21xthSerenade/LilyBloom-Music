package com.lilybloom.music.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp

internal val PAD_HEIGHT = 230.dp
internal val PUCK_RADIUS = 19.dp
internal val DOT_RADIUS = 2.5.dp
internal val FADER_HEIGHT = 150.dp
internal val FADER_WIDTH = 34.dp
internal val TRACK_WIDTH = 5.dp
/** Half the shared 18 dp slider knob; fader travel insets by this. */
internal val KNOB_RADIUS = 9.dp

/** How close to flat a band has to be dragged before it snaps there. */
internal const val ZERO_DETENT_DB = 0.6f

/** Same, for the balance trim's own centre. */
internal const val BALANCE_DETENT = 0.04f

/** Same, for a Tone slider's centre, in percent. */
internal const val PERCENT_DETENT = 1.5f

/** Same, for a Tone knob's centre, as a share of its travel. */
internal const val KNOB_DETENT = 0.015f

internal val KNOB_DIAMETER = 96.dp

/** Vertical drag that turns a knob end to end. */
internal val KNOB_TRAVEL = 180.dp

/** Knob arc: 135° is bottom-left, sweeping 270° clockwise to bottom-right. */
internal const val KNOB_START_ANGLE = 135f
internal const val KNOB_SWEEP_ANGLE = 270f

/** Top of the arc, where a centred knob points. */
internal const val KNOB_CENTRE_ANGLE = 270f
