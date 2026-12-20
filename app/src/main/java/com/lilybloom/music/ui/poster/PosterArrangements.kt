package com.lilybloom.music.ui.poster

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * The card arrangement presets: one tap places every card (position, size,
 * angle and layer against the photo), and the cards stay ordinary dragged
 * cards afterwards, so a preset is a starting point the hand can still
 * move, pinch and turn card by card.
 *
 * A preset is pure data. [slots] says where each card stands as shares of
 * the frame, which is also what the mini preview tile draws, and
 * [applyTo] turns those places into the per-card transforms the renderer
 * already understands. Nothing here knows about the editor's UI state.
 */
internal enum class PosterArrangement {
    GRID, SHELF, TOWER, HERO, RING, CAROUSEL, STACK, STAIRS,
    DIAGONAL, FAN, VORTEX, GALLERY, POLAROID, MAGAZINE, CONCERT, RANDOM,
}

/**
 * One card's place in a preset: centre and width as shares of the frame,
 * [rotation] in degrees, [tilt3d] as its turn around the vertical axis,
 * and [frontOfPhoto] as its layer against the person's photo. The 3D turn
 * is the presets' star effect: every preset stands its cards at a real
 * angle, never flat, and the renderer projects that turn with the same
 * perspective the manual 3D slider uses. Deck order still follows song
 * order, lead card foremost.
 */
internal data class PosterArrangementSlot(
    val centerX: Float,
    val centerY: Float,
    val widthShare: Float,
    val rotation: Float = 0f,
    val frontOfPhoto: Boolean = false,
    /** Turn around the vertical axis in degrees, projected in 3D. */
    val tilt3d: Float = 0f,
)

private fun slot(
    x: Float,
    y: Float,
    width: Float,
    rotation: Float = 0f,
    front: Boolean = true,
    tilt3d: Float = 0f,
) = PosterArrangementSlot(x, y, width, rotation, front, tilt3d)

/** Evenly spread centres between [from] and [to] for [count] cards. */
private fun spread(count: Int, from: Float, to: Float): List<Float> =
    if (count <= 1) {
        listOf((from + to) / 2f)
    } else {
        List(count) { from + (to - from) * it / (count - 1) }
    }

/**
 * Where [count] cards stand under this preset. [seed] only moves
 * [PosterArrangement.RANDOM], so a fresh roll is a fresh scatter while
 * every named layout is exactly itself every time.
 */
internal fun PosterArrangement.slots(count: Int, seed: Long = 1L): List<PosterArrangementSlot> {
    val n = count.coerceIn(1, POSTER_MAX_SONGS)
    if (n == 1) {
        // One card is the poster: centred and large under every preset,
        // with only the preset's own tilt to tell them apart.
        val tilt = when (this) {
            PosterArrangement.FAN, PosterArrangement.POLAROID -> -5f
            PosterArrangement.DIAGONAL, PosterArrangement.STAIRS -> 4f
            PosterArrangement.VORTEX, PosterArrangement.RING -> -3f
            else -> 0f
        }
        // One card still turns in 3D under every preset, each at its own
        // angle, so the star effect is there before a second song joins.
        val turn = when (this) {
            PosterArrangement.CAROUSEL, PosterArrangement.VORTEX -> -22f
            PosterArrangement.FAN, PosterArrangement.RING -> 18f
            PosterArrangement.DIAGONAL, PosterArrangement.STAIRS -> -16f
            PosterArrangement.POLAROID, PosterArrangement.MAGAZINE -> 12f
            PosterArrangement.HERO, PosterArrangement.CONCERT -> -14f
            PosterArrangement.GRID, PosterArrangement.GALLERY -> 10f
            PosterArrangement.SHELF, PosterArrangement.TOWER -> -10f
            PosterArrangement.STACK, PosterArrangement.RANDOM -> 14f
        }
        return listOf(slot(0.5f, 0.47f, 0.80f, tilt, front = true, tilt3d = turn))
    }
    return when (this) {
        PosterArrangement.GRID -> {
            // Rows of two, the last row centred when it holds one card.
            val rows = (n + 1) / 2
            val ys = spread(rows, if (rows == 2) 0.30f else 0.24f, if (rows == 2) 0.66f else 0.72f)
            List(n) { index ->
                val row = index / 2
                val inRow = minOf(2, n - row * 2)
                val x = if (inRow == 1) 0.5f else if (index % 2 == 0) 0.27f else 0.73f
                slot(x, ys[row], 0.42f, front = row == rows - 1, tilt3d = if (x < 0.5f) 14f else -14f)
            }
        }
        PosterArrangement.SHELF -> {
            // Standing in a row along the foot, like sleeves on a shelf,
            // the middle of the row a step in front.
            val xs = spread(n, 0.20f, 0.80f)
            val width = minOf(0.54f, 1.15f / n + 0.16f)
            List(n) { index ->
                val middle = 1f - kotlin.math.abs(index - (n - 1) / 2f) / n
                slot(
                    xs[index],
                    0.64f - middle * 0.04f,
                    width,
                    rotation = if (index % 2 == 0) -2.5f else 2.5f,
                    front = middle > 0.72f,
                    tilt3d = (0.5f - xs[index]) * 44f,
                )
            }
        }
        PosterArrangement.TOWER -> {
            val ys = spread(n, 0.22f, 0.74f)
            List(n) { index ->
                slot(
                    0.5f + if (index % 2 == 0) -0.07f else 0.07f,
                    ys[index],
                    0.48f,
                    rotation = if (index % 2 == 0) -3f else 3f,
                    front = index == n - 1,
                    tilt3d = if (index % 2 == 0) 16f else -16f,
                )
            }
        }
        PosterArrangement.HERO -> {
            // The lead card large in the middle, the rest in a row at its feet.
            val rest = spread(n - 1, 0.22f, 0.78f)
            List(n) { index ->
                if (index == 0) {
                    slot(0.5f, 0.40f, 0.74f, front = true, tilt3d = -16f)
                } else {
                    slot(rest[index - 1], 0.80f, 0.32f, rotation = (index - 2) * 3f, tilt3d = (index - 2) * 10f)
                }
            }
        }
        PosterArrangement.RING -> {
            List(n) { index ->
                val angle = -PI / 2 + index * 2 * PI / n
                slot(
                    0.5f + (cos(angle) * 0.29).toFloat(),
                    0.48f + (sin(angle) * 0.25).toFloat(),
                    0.42f,
                    rotation = (cos(angle) * 14).toFloat(),
                    front = sin(angle) > 0.3,
                    tilt3d = (cos(angle) * -26).toFloat(),
                )
            }
        }
        PosterArrangement.CAROUSEL -> {
            // The lead card centre stage, the others turning away to its
            // sides, smaller and angled the further out they stand.
            val places = listOf(0, -1, 1, -2, 2)
            List(n) { index ->
                val step = places[index]
                slot(
                    0.5f + step * 0.24f,
                    0.48f + kotlin.math.abs(step) * 0.03f,
                    0.64f - kotlin.math.abs(step) * 0.13f,
                    rotation = step * 7f,
                    front = step == 0,
                    // The carousel turn itself: side cards angle away
                    // around the vertical axis, centre card near flat.
                    tilt3d = step * -24f,
                )
            }
        }
        PosterArrangement.STACK -> {
            // A neat deck, each card peeking out from behind the lead.
            List(n) { index ->
                slot(
                    0.47f + index * 0.035f,
                    0.50f - index * 0.028f,
                    0.72f - index * 0.02f,
                    rotation = -5f + index * 2.6f,
                    front = index == 0,
                    tilt3d = 18f - index * 5f,
                )
            }
        }
        PosterArrangement.STAIRS -> {
            val xs = spread(n, 0.24f, 0.76f)
            val ys = spread(n, 0.72f, 0.26f)
            List(n) { index -> slot(xs[index], ys[index], 0.44f, rotation = -4f, front = index == n - 1, tilt3d = -12f - index * 4f) }
        }
        PosterArrangement.DIAGONAL -> {
            val xs = spread(n, 0.25f, 0.75f)
            val ys = spread(n, 0.25f, 0.71f)
            List(n) { index -> slot(xs[index], ys[index], 0.46f, rotation = 6f, front = index == n - 1, tilt3d = 16f - index * 6f) }
        }
        PosterArrangement.FAN -> {
            // Opened like a hand of cards from a pivot below the frame.
            val angles = spread(n, -25f, 25f)
            List(n) { index ->
                val radians = angles[index] * PI.toFloat() / 180f
                slot(
                    0.5f + sin(radians) * 0.52f,
                    0.56f - cos(radians) * 0.10f,
                    0.52f,
                    rotation = angles[index] * 0.85f,
                    front = index == n / 2,
                    tilt3d = angles[index] * -0.9f,
                )
            }
        }
        PosterArrangement.VORTEX -> {
            // A spiral: each card further out, smaller and more turned.
            List(n) { index ->
                val angle = index * 2.4f - PI.toFloat() / 2f
                val radius = 0.06f + index * 0.065f
                slot(
                    0.5f + cos(angle) * radius,
                    0.48f + sin(angle) * radius * 0.85f,
                    0.62f - index * 0.055f,
                    rotation = (index * 16f - 14f).coerceIn(-30f, 34f),
                    front = index == 0,
                    tilt3d = (24f - index * 11f).coerceIn(-28f, 28f),
                )
            }
        }
        PosterArrangement.GALLERY -> {
            // Two uneven columns, hung at different heights like a wall.
            val left = listOf(0.30f, 0.68f, 0.44f)
            val right = listOf(0.42f, 0.78f)
            List(n) { index ->
                if (index % 2 == 0) {
                    slot(0.28f, left[index / 2], 0.44f, front = index == n - 1, tilt3d = 15f)
                } else {
                    slot(0.72f, right[index / 2], 0.40f, rotation = 1.5f, tilt3d = -15f)
                }
            }
        }
        PosterArrangement.POLAROID -> {
            val places = listOf(
                slot(0.32f, 0.30f, 0.50f, -7f, tilt3d = 13f),
                slot(0.70f, 0.38f, 0.48f, 5f, tilt3d = -13f),
                slot(0.36f, 0.62f, 0.52f, -3f, front = true, tilt3d = -10f),
                slot(0.72f, 0.72f, 0.46f, 8f, tilt3d = 11f),
                slot(0.52f, 0.50f, 0.44f, -5f, front = true, tilt3d = 17f),
            )
            places.take(n)
        }
        PosterArrangement.MAGAZINE -> {
            // A cover story large at the top, the rest as a column beside
            // and below it, straight-edged like print.
            val side = spread(maxOf(n - 1, 1), 0.30f, 0.72f)
            List(n) { index ->
                if (index == 0) {
                    slot(0.35f, 0.38f, 0.62f, front = true, tilt3d = 12f)
                } else {
                    slot(0.78f, side[index - 1], 0.34f, tilt3d = -18f)
                }
            }
        }
        PosterArrangement.CONCERT -> {
            // The lead card downstage in front, the rest in an arc behind
            // it like a backing band.
            val back = spread(maxOf(n - 1, 1), 0.20f, 0.80f)
            List(n) { index ->
                if (index == 0) {
                    slot(0.5f, 0.60f, 0.68f, front = true, tilt3d = -14f)
                } else {
                    val x = back[index - 1]
                    slot(
                        x, 0.30f + kotlin.math.abs(x - 0.5f) * 0.16f, 0.38f,
                        rotation = (x - 0.5f) * 22f, tilt3d = (0.5f - x) * 40f,
                    )
                }
            }
        }
        PosterArrangement.RANDOM -> {
            val random = Random(seed)
            List(n) { index ->
                slot(
                    0.26f + random.nextFloat() * 0.48f,
                    0.26f + random.nextFloat() * 0.48f,
                    0.40f + random.nextFloat() * 0.24f,
                    rotation = -18f + random.nextFloat() * 36f,
                    front = index == 0,
                    tilt3d = -24f + random.nextFloat() * 48f,
                )
            }
        }
    }
}

/**
 * This preset as per-card transforms for [songIds] in deck order, ready to
 * replace the editor's transform map whole. Each card keeps its own surface
 * style and effect; position, size, flat angle, 3D turn and layer are the
 * preset's, so applying a preset always shows its 3D star effect instead
 * of leaving whatever turn an earlier edit happened to set.
 *
 * The offsets are measured from the renderer's rolled deck, so the caller
 * also settles the design's scatter to zero: with no scatter the deck's
 * jitter and tilt vanish and every card lands exactly on its slot.
 * [anchorX] and [anchorY] are that deck's anchor as shares of the frame,
 * which the editor knows from whether a person stands in front.
 */
internal fun PosterArrangement.applyTo(
    songIds: List<String>,
    existing: Map<String, PosterCardTransform>,
    ratio: PosterRatio,
    anchorX: Float,
    anchorY: Float,
    seed: Long = 1L,
): Map<String, PosterCardTransform> {
    val places = slots(songIds.size, seed)
    val count = songIds.size.coerceAtLeast(1)
    val wide = ratio.widthRatio > ratio.heightRatio * 1.05f
    // The renderer's card width before any transform, as a share of the
    // frame width: capped by width share and by height alike.
    val widthShare = when {
        wide -> 0.40f
        count == 1 -> 0.84f
        count == 2 -> 0.78f
        else -> 0.72f
    }
    val heightShare = when (count) {
        1 -> 0.80f
        2 -> 0.74f
        else -> 0.68f
    }
    val frameHeightOverWidth = ratio.heightRatio.toFloat() / ratio.widthRatio
    val baseWidth = minOf(widthShare, frameHeightOverWidth * heightShare / 1.42f)
    return songIds.mapIndexed { index, songId ->
        val place = places[index]
        val kept = existing[songId] ?: PosterCardTransform()
        val fanSign = if (index % 2 == 0) 1f else -1f
        val deckScale = 1f - index * 0.045f
        songId to kept.copy(
            offsetX = place.centerX - (anchorX + fanSign * index * 0.045f),
            offsetY = place.centerY - (anchorY - index * 0.028f),
            scale = (place.widthShare / (baseWidth * deckScale)).coerceIn(0.2f, 3f),
            rotation = place.rotation,
            tilt3d = place.tilt3d,
            frontOfPhoto = place.frontOfPhoto,
        )
    }.toMap()
}
