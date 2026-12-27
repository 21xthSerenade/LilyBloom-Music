package com.lilybloom.music.data.settings

import com.lilybloom.music.data.model.HomeLayout
import com.lilybloom.music.data.webdav.update
import com.lilybloom.music.ui.components.VideoThumbnails
import com.lilybloom.music.ui.haptics.HapticsSettings
import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.media3.common.Player
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.auth.AuthStore
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.scrobbling.ScrobbleRetry
import com.lilybloom.music.data.canvas.SpotifyToken
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.proxy.ProxyConfig
import com.lilybloom.music.data.proxy.ProxyProtocol
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.proxy.ProxyRouter
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.playback.AutoMixVisualFeed
import com.lilybloom.music.playback.EqLayout
import com.lilybloom.music.playback.EqualizerPreset
import com.lilybloom.music.ui.player.AutoMixArtworkPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json


/** Whether a stream started under this ceiling may be served by [kind]. */

fun AudioQuality.permits(kind: SourceKind): Boolean = when (this) {
    AudioQuality.LOSSLESS -> true
    AudioQuality.HIGH -> !kind.canServeLossless
    AudioQuality.MEDIUM, AudioQuality.LOW -> kind == SourceKind.YOUTUBE
}

/** Campur mix transition style: blend into the next track, or overlap both. */
enum class CampurMode { SAMBUNG, TUMPUK }

/** PCM format requested from Media3's AudioTrack sink. */
enum class OutputPcmMode(val label: String) {
    PCM_16("16-bit PCM"),
    FLOAT_32("32-bit float"),
}

/** Which exclusive output, if any, a track is sent to unchanged. */
enum class BitPerfectMode {
    OFF,

    /** LilyBloom Music's own USB Audio Class driver on libusb: any Android version. */
    USB_DIRECT,

    /** An AAudio exclusive stream to a built-in DAC, for digital audio players. */
    DAP_EXCLUSIVE,

    /** Android 14's bit-perfect mixer for a USB DAC. */
    USB_ANDROID,
}

/** How much picture data may be prepared before a Video tap on metered data. */
enum class VideoQualityMode {
    HIGH,
    MEDIUM,
    DATA_SAVER,
    OFF,
}

/** What to keep when a track is saved to the device. */
enum class DownloadQuality(
    /** Ceiling for the YouTube Opus ladder. */
    val maxKbps: Int,
    val label: String,
    val detail: String,
    /** Roughly what one four-minute track costs at this rung, sans unit context. */
    val perTrack: String,
    /** Whether a source's bit-exact file is worth keeping, or a transcode will do. */
    val keepsLossless: Boolean,
) {
    STANDARD(128, "Standard", "~128 kbps Opus · fits more on the device", "~4 MB", false),
    HIGH(Int.MAX_VALUE, "High", "Best audio on offer; source quality first", "~8 MB", false),
    LOSSLESS(
        Int.MAX_VALUE,
        "Lossless",
        "Bit-exact if a source has it, best Opus if not",
        "~35 MB",
        true,
    ),
}

/** Where new downloads are stored. Existing files are never moved by a change. */
enum class DownloadLocation {
    PRIVATE,
    MUSIC,
    CUSTOM_FOLDER;

    /** Visible storage uses single-file, broadly playable download formats. */
    val exportCompatible: Boolean get() = this != PRIVATE

    companion object {
        fun fromPersisted(stored: String?, legacyExport: Boolean): DownloadLocation =
            entries.firstOrNull { it.name == stored }
                ?: if (legacyExport) MUSIC else PRIVATE
    }
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"), LIGHT("Light"), DARK("Dark")
}

/** How the app's SF Pro Display is set. */
enum class AppFont { DEFAULT, LEGACY }

/** Which of the equaliser's tabs is driving the sound. */
enum class EqualizerMode {
    /** The tone pad: tilt, contour, and how wide each is. */
    DYNAMIC,

    /** Seven sliders and a preset list. */
    MANUAL,

    /** Tempo and pitch sliders, sample-rate and balance knobs. */
    TONE,
}

/** Stable persisted ordering for each on-device music library. */
enum class LocalMusicSort {
    TITLE_ASC,
    TITLE_DESC,
    DATE_ADDED,
    DATE_MODIFIED,
}

/** Ordering for the track list on an album or playlist page. */
enum class SongSort {
    DEFAULT,

    /** By the file's own track-number tag — only offered on a page whose rows carry one. */
    TRACK_NUMBER,
    TITLE_ASC,
    TITLE_DESC,
    DATE_ADDED_ASC,
    DATE_ADDED_DESC,
}

