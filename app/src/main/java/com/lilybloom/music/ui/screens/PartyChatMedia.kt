package com.lilybloom.music.ui.screens

import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.util.Base64
import android.widget.ImageView
import android.widget.VideoView
import androidx.compose.foundation.Image as ComposeImage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import java.nio.ByteBuffer

/** Chat media: still JPEG, animated GIF, or a motion photo's MP4. */
@Composable
internal fun PartyChatMedia(
    mediaData: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val raw = remember(mediaData) {
        runCatching {
            Base64.decode(mediaData.substringAfter("base64,"), Base64.DEFAULT)
        }.getOrNull()
    } ?: return
    when {
        mediaData.startsWith("data:image/gif") -> {
            AndroidView(
                factory = { context ->
                    ImageView(context).apply {
                        scaleType = if (contentScale == ContentScale.Fit) {
                            ImageView.ScaleType.FIT_CENTER
                        } else {
                            ImageView.ScaleType.CENTER_CROP
                        }
                        val drawable = runCatching {
                            ImageDecoder.decodeDrawable(
                                ImageDecoder.createSource(ByteBuffer.wrap(raw)),
                            )
                        }.getOrNull()
                        setImageDrawable(drawable)
                        (drawable as? AnimatedImageDrawable)?.start()
                    }
                },
                modifier = modifier,
            )
        }
        mediaData.startsWith("data:video/mp4") -> {
            val context = LocalContext.current
            val file = remember(mediaData) {
                runCatching {
                    File(context.cacheDir, "party-motion-${mediaData.hashCode()}.mp4")
                        .apply { if (!exists() || length() != raw.size.toLong()) writeBytes(raw) }
                }.getOrNull()
            } ?: return
            DisposableEffect(file) {
                onDispose { }
            }
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setVideoURI(Uri.fromFile(file))
                        setOnPreparedListener { player ->
                            player.setVolume(0f, 0f)
                            player.isLooping = true
                            start()
                        }
                    }
                },
                modifier = modifier,
            )
        }
        else -> {
            val bitmap = remember(mediaData) {
                BitmapFactory.decodeByteArray(raw, 0, raw.size)
            } ?: return
            ComposeImage(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = contentScale,
                modifier = modifier,
            )
        }
    }
}
