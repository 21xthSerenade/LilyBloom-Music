package com.lilybloom.music.ui.icons

import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp


/** Icons grouped for [LilyBloomIcons]; see that object for the public names. */
internal object LilyBloomPlaybackIcons {

    private const val STROKE = LilyBloomIcons.STROKE
    private val stroke get() = LilyBloomIcons.stroke

    /** Compact list and quotation-bubble shapes used by the player controls. */
    val Queue: ImageVector by lazy {
        ImageVector.Builder(
            name = "bc_queue", defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        ).apply {
            path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                for (y in listOf(6f, 12f, 18f)) {
                    moveTo(8f, y)
                    lineTo(21f, y)
                }
            }
            path(fill = stroke) {
                for (y in listOf(6f, 12f, 18f)) {
                    moveTo(4.35f, y)
                    arcToRelative(1.25f, 1.25f, 0f, true, true, -2.5f, 0f)
                    arcToRelative(1.25f, 1.25f, 0f, true, true, 2.5f, 0f)
                    close()
                }
            }
        }.build()
    }

    val Play: ImageVector by lazy {
        ImageVector.Builder(
            name = "bc_play",
            defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        ).apply {
            path(
                stroke = stroke,
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                fill = stroke,
            ) {
                moveTo(6.8f, 4.8f)
                lineTo(19.2f, 12f)
                lineTo(6.8f, 19.2f)
                close()
            }
        }.build()
    }

    val Shuffle: ImageVector by lazy {
        ImageVector.Builder(
            name = "bc_shuffle",
            defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        ).apply {
            path(
                stroke = stroke,
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(3.4f, 7.4f); lineTo(7f, 7.4f); lineTo(16.6f, 16.6f); lineTo(20.6f, 16.6f)
                moveTo(18.1f, 14.1f); lineTo(20.6f, 16.6f); lineTo(18.1f, 19.1f)
                moveTo(3.4f, 16.6f); lineTo(7f, 16.6f); lineTo(9.8f, 13.9f)
                moveTo(13.9f, 10.1f); lineTo(16.6f, 7.4f); lineTo(20.6f, 7.4f)
                moveTo(18.1f, 4.9f); lineTo(20.6f, 7.4f); lineTo(18.1f, 9.9f)
            }
        }.build()
    }

    val Repeat: ImageVector by lazy { repeatLoop("bc_repeat") }

    internal val QueueRepeat: ImageVector by lazy { queueRepeatGlyph("bc_queue_repeat", one = false) }

    internal val QueueRepeatOne: ImageVector by lazy { queueRepeatGlyph("bc_queue_repeat_one", one = true) }

    /** The queue's rounded counter-running arrows; One shortens the top run for the numeral. */
    private fun queueRepeatGlyph(name: String, one: Boolean): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        ).apply {
            val upperTip = if (one) 16.1f else 19.4f
            val upperShoulder = upperTip - 2.7f
            path(stroke = stroke, strokeLineWidth = 2.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 11.1f)
                curveTo(4f, 8.8f, 5.8f, 7f, 8f, 7f)
                lineTo(upperTip, 7f)
                moveTo(upperShoulder, 4.3f); lineTo(upperTip, 7f); lineTo(upperShoulder, 9.7f)

                moveTo(20f, 12.9f)
                curveTo(20f, 15.2f, 18.2f, 17f, 16f, 17f)
                lineTo(4.6f, 17f)
                moveTo(7.3f, 14.3f); lineTo(4.6f, 17f); lineTo(7.3f, 19.7f)
            }
            if (one) {
                path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                    moveTo(18.9f, 6.2f); lineTo(20.6f, 5.1f); lineTo(20.6f, 10.1f)
                }
            }
        }.build()

    /** Two straight runs joined by semicircles, with the arrow heads lying flat at the ends of. */
    private fun repeatLoop(name: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        ).apply {
            path(
                stroke = stroke,
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(8.6f, 7.6f)
                lineTo(15.4f, 7.6f)
                arcToRelative(4.4f, 4.4f, 0f, isMoreThanHalf = false, isPositiveArc = true, 0f, 8.8f)
                lineTo(8.6f, 16.4f)
                arcToRelative(4.4f, 4.4f, 0f, isMoreThanHalf = false, isPositiveArc = true, 0f, -8.8f)
                close()
                moveTo(13.5f, 5.7f); lineTo(15.4f, 7.6f); lineTo(13.5f, 9.5f)
                moveTo(10.5f, 14.5f); lineTo(8.6f, 16.4f); lineTo(10.5f, 18.3f)
            }
        }.build()

    /** AutoPlay's lemniscate. */
    val Infinity: ImageVector by lazy {
        ImageVector.Builder(
            name = "bc_infinity",
            defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        ).apply {
            path(
                stroke = stroke,
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 12f)
                curveTo(10.1f, 9.1f, 8.7f, 8f, 7.1f, 8f)
                arcToRelative(4f, 4f, 0f, isMoreThanHalf = false, isPositiveArc = false, 0f, 8f)
                curveTo(8.7f, 16f, 10.1f, 14.9f, 12f, 12f)
                curveTo(13.9f, 9.1f, 15.3f, 8f, 16.9f, 8f)
                arcToRelative(4f, 4f, 0f, isMoreThanHalf = false, isPositiveArc = true, 0f, 8f)
                curveTo(15.3f, 16f, 13.9f, 14.9f, 12f, 12f)
            }
        }.build()
    }

    /** Outlined disc behind a solid disc with a center hole, for the queue's AutoMix control. */
    internal val QueueAutoMix: ImageVector by lazy {
        ImageVector.Builder(
            name = "bc_queue_automix",
            defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        ).apply {
            path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(11.7f, 16.5f)
                arcToRelative(5.65f, 5.65f, 0f, isMoreThanHalf = true, isPositiveArc = true, 0f, -9f)
            }
            path(fill = stroke, pathFillType = PathFillType.EvenOdd) {
                moveTo(9.4f, 12f)
                arcToRelative(5.8f, 5.8f, 0f, isMoreThanHalf = false, isPositiveArc = true, 11.6f, 0f)
                arcToRelative(5.8f, 5.8f, 0f, isMoreThanHalf = false, isPositiveArc = true, -11.6f, 0f)
                close()
                moveTo(13.8f, 12f)
                arcToRelative(1.4f, 1.4f, 0f, isMoreThanHalf = false, isPositiveArc = true, 2.8f, 0f)
                arcToRelative(1.4f, 1.4f, 0f, isMoreThanHalf = false, isPositiveArc = true, -2.8f, 0f)
                close()
            }
        }.build()
    }

    /** Crossfade envelope: bars fall then rise, for the queue's Campur control. */
    internal val QueueCampur: ImageVector by lazy {
        ImageVector.Builder(
            name = "bc_queue_campur",
            defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        ).apply {
            path(stroke = stroke, strokeLineWidth = STROKE, strokeLineCap = StrokeCap.Round) {
                for ((x, half) in listOf(
                    4f to 6f, 7f to 4f, 10f to 2f,
                    14f to 2f, 17f to 4f, 20f to 6f,
                )) {
                    moveTo(x, 12f - half)
                    lineTo(x, 12f + half)
                }
            }
        }.build()
    }

    /** AirPlay: three open rings over a solid triangle. */
    val AirPlay: ImageVector by lazy {
        ImageVector.Builder(
            name = "bc_airplay",
            defaultWidth = 24.dp,
            defaultHeight = (24f * AIRPLAY_HEIGHT / AIRPLAY_WIDTH).dp,
            viewportWidth = AIRPLAY_WIDTH,
            viewportHeight = AIRPLAY_HEIGHT,
        ).apply {
            group(translationX = AIRPLAY_INSET, translationY = AIRPLAY_INSET) {
                listOf(
                    "M0 12.8125C0 16.5137 1.5918 19.8535 4.12109 22.1777C4.25781 22.3145 4.41406 22.3047 4.53125 22.168L5.04883 21.6016C5.16602 21.4453 5.15625 21.3086 5.01953 21.1816C2.77344 19.0918 1.33789 16.1035 1.33789 12.8125C1.33789 6.55273 6.52344 1.35742 12.8027 1.35742C19.0918 1.35742 24.2676 6.55273 24.2676 12.8125C24.2676 16.1133 22.8223 19.1113 20.5664 21.1914C20.4297 21.3281 20.4199 21.4648 20.5371 21.6113L21.0547 22.1875C21.1719 22.3242 21.3281 22.334 21.4551 22.1973C24.0039 19.873 25.6055 16.5234 25.6055 12.8125C25.6055 5.79102 19.873 0 12.8027 0C5.74219 0 0 5.79102 0 12.8125Z",
                    "M3.67188 12.8125C3.67188 15.4199 4.77539 17.7637 6.5625 19.4238C6.69922 19.5605 6.85547 19.541 6.97266 19.4043L7.48047 18.8574C7.61719 18.7207 7.59766 18.5645 7.4707 18.418C5.9668 17.0215 5.01953 15.0195 5.01953 12.8125C5.01953 8.55469 8.53516 5.0293 12.8027 5.0293C17.0801 5.0293 20.5859 8.55469 20.5859 12.8125C20.5859 15.0293 19.6387 17.041 18.125 18.4277C17.998 18.5742 17.9785 18.7305 18.1055 18.8672L18.623 19.4336C18.7402 19.5703 18.8965 19.5801 19.0332 19.4434C20.8203 17.7832 21.9434 15.4297 21.9434 12.8125C21.9434 7.80273 17.8418 3.67188 12.8027 3.67188C7.76367 3.67188 3.67188 7.80273 3.67188 12.8125Z",
                    "M7.33398 12.8125C7.33398 14.3164 7.97852 15.6836 8.99414 16.6406C9.12109 16.7773 9.27734 16.7773 9.4043 16.6309L9.92188 16.0938C10.0586 15.9473 10.0488 15.8008 9.93164 15.6543C9.16992 14.9512 8.69141 13.9258 8.69141 12.8125C8.69141 10.5664 10.5566 8.69141 12.8027 8.69141C15.0488 8.69141 16.9238 10.5664 16.9238 12.8125C16.9238 13.9355 16.4355 14.9707 15.6543 15.6738C15.5371 15.8203 15.5273 15.9668 15.6641 16.1133L16.1914 16.6602C16.3184 16.7969 16.4648 16.7969 16.5918 16.6602C17.627 15.7031 18.2715 14.3262 18.2715 12.8125C18.2715 9.81445 15.8203 7.34375 12.8027 7.34375C9.79492 7.34375 7.33398 9.81445 7.33398 12.8125Z",
                ).forEach { data ->
                    addPath(
                        pathData = PathParser().parsePathString(data).toNodes(),
                        fill = stroke,
                        stroke = stroke,
                        strokeLineWidth = AIRPLAY_RING_STROKE,
                        strokeLineJoin = StrokeJoin.Round,
                    )
                }
                addPath(
                    pathData = PathParser().parsePathString(
                        "M5.07812 25.2148L20.4883 25.2148C21.0059 25.2148 21.2012 24.668 20.8789 24.2969L13.2715 15.6934C13.0176 15.4004 12.5586 15.4004 12.3047 15.6934L4.69727 24.2969C4.36523 24.6777 4.57031 25.2148 5.07812 25.2148Z",
                    ).toNodes(),
                    fill = stroke,
                    stroke = stroke,
                    strokeLineWidth = AIRPLAY_TRIANGLE_STROKE,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
    }

    /** How much each ring is thickened, in the glyph's own units (about 26 to its width). */
    private const val AIRPLAY_RING_STROKE = 0.6f

    /** The triangle's, which rounds its corners by half this. */
    private const val AIRPLAY_TRIANGLE_STROKE = 1.6f

    /** Half the widest stroke, so nothing reaches past the box. */
    private const val AIRPLAY_INSET = AIRPLAY_TRIANGLE_STROKE / 2f

    private const val AIRPLAY_WIDTH = 25.9668f + AIRPLAY_INSET * 2f

    private const val AIRPLAY_HEIGHT = 25.6348f + AIRPLAY_INSET * 2f

}
