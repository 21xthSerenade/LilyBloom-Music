package com.lilybloom.music.lockscreen

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.lilybloom.music.R

/**
 * How the ambient player gets itself onto a locked phone without a tap.
 *
 * A widget tap could always open [AmbientActivity] — it is
 * `showWhenLocked` and `turnScreenOn` in the manifest and again at
 * runtime — but nothing ever opened it on its own, so a listener who
 * locked the phone mid-song, or pressed play on a headset, never saw
 * it. The platform's one door for that is a full-screen intent on a
 * notification: while the device is locked or the screen is off, the
 * system launches the intent instead of merely posting the
 * notification. The playback service attaches it to the media
 * notification it already posts (see PlaybackService), only while
 * ambient is on, something is playing, and the keyguard is up — the
 * same notification, no second one, and nothing at all while the
 * phone is unlocked in the listener's hand.
 *
 * Android 14 took the permission back: `USE_FULL_SCREEN_INTENT` is no
 * longer granted at install outside calling and alarm apps, and the
 * listener has to allow it on a system screen
 * ([Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT]). [canUse] is
 * that check; Settings explains it in a popup when the ambient
 * switch is turned on without it, and routes there. Refusing costs
 * only the automatic appearance — the widget button still opens the
 * player, and playback and the media card are untouched either way.
 * It is an extra, never a gate.
 *
 * Some OEM lock screens add a second, per-app switch of their own
 * ("Show on Lock screen" and friends) that no API can read.
 * [oemGuidanceRes] names the one this phone's maker is known to
 * hide, for the popup and the Settings footer; where the maker is
 * not recognised it says where such a switch usually lives.
 */
object AmbientFullScreen {

    /**
     * Whether the system will honour a full-screen intent from this
     * app right now. Always true before Android 14, where the
     * permission is granted at install; from 14 it is the listener's
     * per-app allowance.
     */
    fun canUse(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager?.canUseFullScreenIntent() == true
    }

    /**
     * The system screen where the Android 14 allowance is flipped,
     * opened on this app. Null before 14, where there is no such
     * screen and nothing to allow.
     */
    fun settingsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < 34) return null
        return Intent(
            Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
            Uri.parse("package:${context.packageName}"),
        )
    }

    /** Whether the keyguard is up — the only state ambient auto-appears in. */
    fun isLocked(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    /**
     * The intent the notification carries. SingleTop on the activity
     * means a second delivery while ambient is already up is a
     * no-op rather than a second copy of the screen.
     */
    fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, AmbientActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * Puts the full-screen intent on [notification] when every
     * condition holds — ambient on, [playing], keyguard up, and the
     * Android 14 allowance granted — and reports whether it did.
     * The caller owns the de-duplication (once per track per lock),
     * because only it sees the sequence of notifications.
     */
    fun attach(context: Context, notification: Notification, playing: Boolean): Boolean {
        if (!playing) return false
        if (!AmbientPreferences.isEnabled(context)) return false
        if (!isLocked(context)) return false
        if (!canUse(context)) return false
        notification.fullScreenIntent = pendingIntent(context)
        // The media card is public on the lock screen already; say so
        // here too, so an OEM that defaults notifications to hidden
        // does not swallow the launch with the card.
        notification.visibility = Notification.VISIBILITY_PUBLIC
        @Suppress("DEPRECATION")
        notification.priority = Notification.PRIORITY_HIGH
        return true
    }

    /**
     * The extra lock-screen switch this phone's maker is known to
     * keep, as a string resource. Matched on the manufacturer the
     * build reports; the generic line covers everyone else.
     */
    fun oemGuidanceRes(): Int = when (Build.MANUFACTURER.lowercase()) {
        "xiaomi", "redmi", "poco" -> R.string.ambient_oem_xiaomi
        "oppo", "realme", "oneplus" -> R.string.ambient_oem_coloros
        "vivo", "iqoo" -> R.string.ambient_oem_vivo
        "samsung" -> R.string.ambient_oem_samsung
        "huawei", "honor" -> R.string.ambient_oem_huawei
        "infinix", "tecno", "itel", "transsion" -> R.string.ambient_oem_transsion
        else -> R.string.ambient_oem_generic
    }

    private const val REQUEST_CODE = 0xA11B
}
