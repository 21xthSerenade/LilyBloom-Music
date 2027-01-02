package com.lilybloom.music.ui.songguess

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.lilybloom.music.R
import com.lilybloom.music.data.songguess.DuelHistoryEntry
import com.lilybloom.music.data.songguess.DuelHistoryPlayer
import com.lilybloom.music.data.songguess.SongGuessDuelHistory
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class DuelPosterText(
    val headline: String,
    val resultLabel: String,
    val rankLine: String,
    val scoreLine: String,
    val dateLine: String,
    val gameTitle: String,
)

/** Renders and shares a local 4:5 result poster; no server round-trip is needed. */
internal suspend fun shareDuelPoster(
    context: Context,
    entry: DuelHistoryEntry,
    text: DuelPosterText,
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val bitmap = renderDuelPoster(context, entry, text)
        val folder = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(folder, "lilybloom-duel-${entry.finishedAtMs}.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "${text.headline} · ${text.rankLine}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        withContext(Dispatchers.Main) {
            context.startActivity(Intent.createChooser(intent, text.resultLabel))
        }
        true
    }.getOrDefault(false)
}

private fun renderDuelPoster(
    context: Context,
    entry: DuelHistoryEntry,
    text: DuelPosterText,
): Bitmap {
    val width = 1080
    val height = 1350
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    paint.shader = LinearGradient(
        0f,
        0f,
        width.toFloat(),
        height.toFloat(),
        intArrayOf(
            AndroidColor.rgb(36, 17, 47),
            AndroidColor.rgb(16, 24, 39),
            AndroidColor.rgb(7, 16, 24),
        ),
        null,
        Shader.TileMode.CLAMP,
    )
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    paint.shader = null

    // Integrated watermark: large faint lily marks are part of the artwork,
    // not a removable strip pasted over the finished poster.
    drawLily(context, canvas, RectF(650f, -90f, 1240f, 430f), 42)
    drawLily(context, canvas, RectF(-170f, 900f, 360f, 1360f), 34)
    drawLily(context, canvas, RectF(72f, 66f, 168f, 150f), 255)

    paint.color = AndroidColor.WHITE
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    paint.textSize = 38f
    canvas.drawText("LilyBloom Music", 190f, 112f, paint)
    paint.color = AndroidColor.argb(190, 255, 255, 255)
    paint.textSize = 30f
    canvas.drawText(text.gameTitle, 190f, 154f, paint)

    paint.color = AndroidColor.rgb(255, 122, 168)
    paint.textSize = 34f
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    canvas.drawText(text.resultLabel.uppercase(), 72f, 252f, paint)

    paint.color = AndroidColor.WHITE
    paint.textSize = fitTextSize(text.headline, 936f, 92f, paint)
    drawWrapped(canvas, text.headline, 72f, 352f, 936f, paint, 104f, maxLines = 2)

    paint.textSize = 42f
    paint.color = AndroidColor.argb(225, 255, 255, 255)
    canvas.drawText(text.rankLine, 72f, 590f, paint)
    paint.textSize = 36f
    paint.color = AndroidColor.argb(190, 255, 255, 255)
    canvas.drawText(text.scoreLine, 72f, 642f, paint)
    canvas.drawText(text.dateLine, 72f, 692f, paint)

    val shown = entry.players.take(8)
    var y = 752f
    shown.forEach { player ->
        drawLeaderboardRow(context, canvas, player, y)
        y += 62f
    }

    // Footer watermark stays inside the safe area and repeats the brand.
    drawLily(context, canvas, RectF(72f, 1252f, 138f, 1310f), 235)
    paint.color = AndroidColor.WHITE
    paint.textSize = 34f
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    canvas.drawText("LilyBloom Music · ${text.gameTitle}", 154f, 1296f, paint)
    return bitmap
}

private fun drawLeaderboardRow(
    context: Context,
    canvas: Canvas,
    player: DuelHistoryPlayer,
    top: Float,
) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val rect = RectF(64f, top, 1016f, top + 54f)
    paint.color = if (player.isMe) {
        AndroidColor.argb(92, 255, 122, 168)
    } else {
        AndroidColor.argb(42, 255, 255, 255)
    }
    canvas.drawRoundRect(rect, 24f, 24f, paint)

    paint.color = AndroidColor.WHITE
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    paint.textSize = 30f
    canvas.drawText(player.rank.toString(), 88f, top + 38f, paint)
    drawAvatar(context, canvas, player, 142f, top + 5f, 44f)
    paint.textSize = 32f
    val nickname = ellipsize(player.nickname, 500f, paint)
    canvas.drawText(nickname, 202f, top + 38f, paint)
    paint.textAlign = Paint.Align.RIGHT
    canvas.drawText(formatGuessNumber(player.score), 982f, top + 38f, paint)
    paint.textAlign = Paint.Align.LEFT
}

private fun drawAvatar(
    context: Context,
    canvas: Canvas,
    player: DuelHistoryPlayer,
    left: Float,
    top: Float,
    size: Float,
) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val file = SongGuessDuelHistory.avatarFile(context, player)
    val avatar = file?.let { BitmapFactory.decodeFile(it.absolutePath) }
    if (avatar != null) {
        val side = min(avatar.width, avatar.height)
        val source = Rect(
            (avatar.width - side) / 2,
            (avatar.height - side) / 2,
            (avatar.width + side) / 2,
            (avatar.height + side) / 2,
        )
        canvas.save()
        val path = android.graphics.Path().apply {
            addCircle(left + size / 2, top + size / 2, size / 2, android.graphics.Path.Direction.CW)
        }
        canvas.clipPath(path)
        canvas.drawBitmap(avatar, source, RectF(left, top, left + size, top + size), paint)
        canvas.restore()
        avatar.recycle()
    } else {
        paint.color = AndroidColor.WHITE
        canvas.drawCircle(left + size / 2, top + size / 2, size / 2, paint)
        paint.color = AndroidColor.BLACK
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = size * 0.48f
        paint.textAlign = Paint.Align.CENTER
        val initial = player.nickname.trim().firstOrNull()?.uppercase() ?: "?"
        canvas.drawText(initial, left + size / 2, top + size * 0.68f, paint)
        paint.textAlign = Paint.Align.LEFT
    }
}

private fun drawLily(context: Context, canvas: Canvas, bounds: RectF, alpha: Int) {
    val drawable = ResourcesCompat.getDrawable(context.resources, R.drawable.ic_lily_white, null)
        ?: return
    drawable.alpha = alpha
    drawable.bounds = Rect(
        bounds.left.toInt(),
        bounds.top.toInt(),
        bounds.right.toInt(),
        bounds.bottom.toInt(),
    )
    drawable.draw(canvas)
}

private fun fitTextSize(text: String, maxWidth: Float, start: Float, paint: Paint): Float {
    var size = start
    paint.textSize = size
    while (size > 48f && paint.measureText(text) > maxWidth && !text.contains(' ')) {
        size -= 4f
        paint.textSize = size
    }
    return size
}

private fun drawWrapped(
    canvas: Canvas,
    text: String,
    x: Float,
    firstBaseline: Float,
    maxWidth: Float,
    paint: Paint,
    lineHeight: Float,
    maxLines: Int,
) {
    val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
    val lines = mutableListOf<String>()
    var current = ""
    for (word in words) {
        val candidate = if (current.isEmpty()) word else "$current $word"
        if (paint.measureText(candidate) <= maxWidth || current.isEmpty()) {
            current = candidate
        } else {
            lines += current
            current = word
            if (lines.size == maxLines - 1) break
        }
    }
    if (current.isNotBlank() && lines.size < maxLines) {
        val consumed = lines.joinToString(" ").split(Regex("\\s+")).filter { it.isNotBlank() }.size
        val rest = words.drop(consumed).joinToString(" ")
        lines += ellipsize(rest, maxWidth, paint)
    }
    lines.take(maxLines).forEachIndexed { index, line ->
        canvas.drawText(line, x, firstBaseline + index * lineHeight, paint)
    }
}

private fun ellipsize(text: String, maxWidth: Float, paint: Paint): String {
    if (paint.measureText(text) <= maxWidth) return text
    var value = text
    while (value.length > 1 && paint.measureText("$value…") > maxWidth) {
        value = value.dropLast(1)
    }
    return "$value…"
}
