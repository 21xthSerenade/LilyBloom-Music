package com.lilybloom.music.playback

/** Crossfade constants used only inside this package. */
/** How much of the fade the low end takes to change hands. */
internal const val BASS_SWAP_WIDTH = 0.10

/** Advanced: the low end changes hands over this many beats, ending on the swap beat. */
internal const val SWAP_BEATS = 0.5

/** Where a filter ride hands its low end over, before bar-snapping. */
internal const val FILTER_BASS_SWAP_AT = 0.5

internal const val VOCAL_SAFE_ENTRY_OPEN_BY = 0.78

/** An echo out's dry signal fades over this many beats. */
internal const val ECHO_KILL_BEATS = 4.0

/** [ENTRY_OPEN_BY]'s counterpart for a beat-matched blend. */
internal const val BLEND_ENTRY_OPEN_BY = 0.45

internal const val BLEND_ENTRY_CLASH_OPEN_BY = 0.7

/** Where [BLEND_EXIT_FROM] and [BLEND_EXIT_LOW_PASS_HZ] go at a full collision. */
internal const val BLEND_EXIT_CLASH_FROM = 0.12

/** Where the outgoing track starts losing its top on a beat-matched blend. */
internal const val BLEND_EXIT_FROM = 0.3

/** Where in the blend the session moves to the incoming track: halfway. */
internal const val HANDOFF_AT = 0.5f

/** Arming only waits on a buffer now — nothing is being converged. */
internal const val ARM_STEP_MS = 40L

internal const val FADE_STEP_MS = 30L

/** A new position report landed somewhere in the last fade tick. */
internal const val HALF_TICK_NANOS = FADE_STEP_MS * 500_000L

/** Never run a stalled player's position on further than its loop could plausibly sleep. */
internal const val MAX_EXTRAPOLATION_NANOS = 600_000_000L

internal const val BAIL_STEP_MS = 15L

/** The loop mix's tick: fine enough for the handoff and the beat pulse. */
internal const val LOOP_STEP_MS = 20L

/** A retired sink has long stopped rendering by then. */
internal const val LOOP_RENDERER_CLOSE_DELAY_MS = 1_500L

/** A step every this long when the track has no beat to step on. */
internal const val EASE_FALLBACK_STEP_MS = 500L

/** Short silence around an audible AudioTrack PlaybackParams update. */
internal const val SPEED_NOTCH_STEPS = 2
internal const val SPEED_NOTCH_STEP_MS = 2L
internal const val SPEED_NOTCH_HOLD_MS = 2L
internal const val SPEED_CHANGE_EPSILON = 0.0001f

/** Shape of the outgoing low-pass against fade progress. */
internal const val FILTER_SWEEP_SHAPE = 0.75

/** Where the incoming track's high-pass starts on a filter ride. */
internal const val ENTRY_HIGH_PASS_HZ = 1_200.0

/** How far into the fade the incoming track is fully open again. */
internal const val ENTRY_OPEN_BY = 0.6

/** Shape of the incoming high-pass's descent; see [entryHighPass]. */
internal const val ENTRY_SHAPE = 0.35

/** How far [rideVocalSeparation] closes the outgoing track's top at a full collision. */
internal const val VOCAL_SEPARATION_FLOOR_HZ = 1_600.0

/** Where the incoming track's high-pass starts in [rideVocalSeparation]. */
internal const val VOCAL_SEPARATION_HIGH_PASS_HZ = 700.0

/** [ENTRY_HIGH_PASS_HZ]'s counterpart for a beat-matched blend: lower, and briefer. */
internal const val BLEND_ENTRY_HIGH_PASS_HZ = 520.0

/** Where [BLEND_ENTRY_HIGH_PASS_HZ] and [BLEND_ENTRY_OPEN_BY] go at a full vocal. */
internal const val BLEND_ENTRY_CLASH_HIGH_PASS_HZ = 950.0
internal const val BLEND_EXIT_CLASH_LOW_PASS_HZ = 1_100.0

/** Where that low-pass lands by the end of the blend. */
internal const val BLEND_EXIT_LOW_PASS_HZ = 2_200.0

/** Hands off early when the outgoing track is this close to its end. */
internal const val HANDOFF_GUARD_MS = 400L

/** How far a freshly derived beat anchor may sit from the published one before it is worth. */
internal const val ANCHOR_TOLERANCE_NANOS = 25_000_000L

/** Relative tempo change worth re-publishing; beatmatch rates are fixed per blend. */
internal const val TEMPO_TOLERANCE = 0.005f

internal const val IDLE_STEP_MS = 250L

/** The loop mix's setup: how far ahead its loop must start. */
internal const val LOOP_SETUP_SECONDS = 15.0
internal const val LOOP_ARM_LEAD_MS = 12_000L
internal const val LOOP_MIN_LEAD_MS = 9_000L
internal const val LOOP_BUILD_TIMEOUT_MS = 8_000L

/** After the incoming player starts, how long its clock settles before it is measured. */
internal const val LOOP_ALIGN_SETTLE_SECONDS = 1.2
internal const val LOOP_ALIGN_ROUNDS = 3
internal const val LOOP_ALIGN_SAMPLES = 15
internal const val LOOP_ALIGN_SAMPLE_MS = 30L

/** Past the incoming player's takeover, before the outgoing one is retired. */
internal const val LOOP_END_MARGIN_SECONDS = 0.3

/** A position this far back is a loop wrap; and how often the ramp re-anchors controllers. */
internal const val LOOP_WRAP_MS = 400L
internal const val LOOP_ANNOUNCE_MS = 2_000L

