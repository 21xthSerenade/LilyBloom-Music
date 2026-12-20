package com.lilybloom.music.data

import android.graphics.Bitmap

/**
 * A mild unsharp mask for artwork that had to be upscaled to the size it
 * is drawn at — a 480px sleeve in a 720px widget, a small embedded cover
 * on the ambient screen.
 *
 * This is not an upscale and does not pretend to be one: no detail is
 * invented. Bilinear upscaling softens edges that were in the source,
 * and a 3×3 unsharp pass puts some of that edge contrast back, which is
 * the difference between "soft" and "clean" at widget and lock-screen
 * sizes. Callers apply it only when the source really was smaller than
 * the drawn size, and only into bitmaps that are then cached (the widget
 * composites, the ambient cover for one track), so the pixel loop runs
 * once per cover per surface, never per frame.
 *
 * The kernel is the classic cross: centre `1 + 4a`, each orthogonal
 * neighbour `-a`. At [DEFAULT_AMOUNT] that is a gentle lift; past about
 * 0.6 the halos around type on a sleeve start to show.
 */
internal object ArtworkSharpen {

    const val DEFAULT_AMOUNT = 0.35f

    /** Above this many pixels the loop costs more than the softness does. */
    private const val MAX_PIXELS = 1_600_000

    /**
     * [source] sharpened in place when it is a mutable software bitmap,
     * or a sharpened copy when it is not. Returns [source] itself when
     * there is nothing sensible to do (too small to have neighbours, or
     * larger than [MAX_PIXELS]).
     */
    fun sharpen(source: Bitmap, amount: Float = DEFAULT_AMOUNT): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 3 || h < 3 || w.toLong() * h > MAX_PIXELS || amount <= 0f) return source
        val target = if (source.isMutable && source.config == Bitmap.Config.ARGB_8888) {
            source
        } else {
            source.copy(Bitmap.Config.ARGB_8888, true) ?: return source
        }
        val pixels = IntArray(w * h)
        target.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = pixels.copyOf()
        val centre = 1f + 4f * amount
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                val c = pixels[i]
                val up = pixels[i - w]
                val down = pixels[i + w]
                val left = pixels[i - 1]
                val right = pixels[i + 1]
                var packed = c and ALPHA_MASK
                for (shift in CHANNEL_SHIFTS) {
                    val value = centre * ((c shr shift) and 0xFF) -
                        amount * (((up shr shift) and 0xFF) + ((down shr shift) and 0xFF) +
                            ((left shr shift) and 0xFF) + ((right shr shift) and 0xFF))
                    packed = packed or (value.toInt().coerceIn(0, 255) shl shift)
                }
                out[i] = packed
            }
        }
        target.setPixels(out, 0, w, 0, 0, w, h)
        return target
    }

    private const val ALPHA_MASK = 0xFF shl 24
    private val CHANNEL_SHIFTS = intArrayOf(16, 8, 0)
}
