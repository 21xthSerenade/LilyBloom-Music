package com.lilybloom.music.lockscreen

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.lilybloom.music.R

/** How the ambient player gets itself onto a locked phone without a tap. */
object AmbientFullScreen {

    /** Why the automatic appearance would not happen right now, in the order the listener can fix
     * it. Settings names the exact state instead of a generic off, and [post] records it in
     * [lastBlocked] rather than failing silently. */
    enum class Blocked {
        /** Everything the platform asks for is in place. */
        NONE,

        /** App notifications are off entirely. */
        NOTIFICATIONS_OFF,

        /** The ambient channel was turned off (importance none). */
        CHANNEL_BLOCKED,

        /** The channel exists below High, so no full-screen launch. */
        CHANNEL_TOO_QUIET,

        /** The channel does not exist yet; creating it is the fix. */
        CHANNEL_MISSING,

        /** Android 14's full-screen allowance is not granted. */
        FULL_SCREEN_NOT_ALLOWED,
    }

    /** The reason the last [post] attempt did not alert, or [Blocked.NONE] after a post that went
     * out. Read by Settings so a blocked ambient is a named state with a way out, never a silent
     * absence. */
    @Volatile
    var lastBlocked: Blocked = Blocked.NONE
        private set

    /** The ambient channel: high importance, silent. See [ensureChannel]. v2, not v1: a channel
     * whose importance was set to none keeps that state when the same id is created again, and
     * creating it at High cannot raise it back. */
    const val CHANNEL_ID = "lilybloom_ambient_v2"

    /** The blocked predecessor [ensureChannel] removes. */
    private const val LEGACY_CHANNEL_ID = "lilybloom_ambient_v1"

    /** The ambient notification's own id, never the media card's. */
    const val NOTIFICATION_ID = 0xA11C

    /** True while [AmbientActivity] is resumed. Posting a full-screen intent over a player that is
     * already up would only stack a second alert in the shade for the same screen. */
    @Volatile
    var isShowing: Boolean = false

    /** Whether the system will honour a full-screen intent from this app right now. Always true
     * before Android 14, where the permission is granted at install; from 14 it is the listener's
     * per-app allowance. */
    fun canUse(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager?.canUseFullScreenIntent() == true
    }

    /** The system screen where the Android 14 allowance is flipped, opened on this app. Null before
     * 14, where there is no such screen and nothing to allow. */
    fun settingsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < 34) return null
        return Intent(
            Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
            Uri.parse("package:${context.packageName}"),
        )
    }

    /** Creates the ambient channel at IMPORTANCE_HIGH and silent, and removes the legacy v1
     * channel. */
    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.ambient_display),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.ambient_channel_description)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        runCatching { manager.createNotificationChannel(channel) }
        runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
    }

    /** Whether the ambient notification can alert at all: app notifications allowed and this
     * channel still at High. */
    fun alertsAllowed(context: Context): Boolean =
        channelBlocked(context) == Blocked.NONE

    /** The notification half of the blocked state, exactly: notifications off, the channel missing,
     * blocked, or merely too quiet are different fixes on different system screens, so they are
     * reported as different states. */
    fun channelBlocked(context: Context): Blocked {
        val manager = context.getSystemService(NotificationManager::class.java)
            ?: return Blocked.NOTIFICATIONS_OFF
        if (!manager.areNotificationsEnabled()) return Blocked.NOTIFICATIONS_OFF
        val channel = manager.getNotificationChannel(CHANNEL_ID)
            ?: return Blocked.CHANNEL_MISSING
        return when {
            channel.importance == NotificationManager.IMPORTANCE_NONE ->
                Blocked.CHANNEL_BLOCKED
            channel.importance < NotificationManager.IMPORTANCE_HIGH ->
                Blocked.CHANNEL_TOO_QUIET
            else -> Blocked.NONE
        }
    }

    /** The whole blocked state: the channel first, then the Android 14 full-screen allowance, so
     * the guide walks the listener through the fixes in the order they unblock each other. */
    fun blocked(context: Context): Blocked {
        val channel = channelBlocked(context)
        if (channel != Blocked.NONE) return channel
        return if (canUse(context)) Blocked.NONE else Blocked.FULL_SCREEN_NOT_ALLOWED
    }

    /** The system screen that can fix the current notification state. */
    fun channelSettingsIntent(context: Context): Intent {
        ensureChannel(context)
        if (channelBlocked(context) == Blocked.NOTIFICATIONS_OFF) {
            return Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        }
        return Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_ID)
        }
    }

    /** Whether the panel is awake; screen off launches ambient too. */
    fun isScreenOn(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isInteractive == true

    /** Whether the keyguard is up — the state ambient auto-appears in. */
    fun isLocked(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    /** The intent the notification carries. SingleTop on the activity means a second delivery while
     * ambient is already up is a no-op rather than a second copy of the screen. */
    /** The launch itself, shared by the notification, the watcher and the widgets' ambient buttons. */
    fun activityIntent(context: Context): Intent =
        Intent(context, AmbientActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }

    fun pendingIntent(context: Context): PendingIntent {
        return PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            activityIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Cancels and re-posts the ambient notification so the system treats it as a fresh alert and
     * launches its full-screen intent. */
    fun post(context: Context, title: String?, artist: String?): Boolean {
        if (!AmbientPreferences.isEnabled(context)) return false
        ensureChannel(context)
        val blocked = blocked(context)
        lastBlocked = blocked
        if (blocked != Blocked.NONE) return false
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_logo)
            .setContentTitle(
                title?.takeIf { it.isNotBlank() }
                    ?: context.getString(R.string.ambient_display),
            )
            .setContentText(
                artist?.takeIf { it.isNotBlank() }
                    ?: context.getString(R.string.now_playing),
            )
            // Alarm beside calls is what the platform launches
            // full-screen; silent on a silent channel, so the
            // category never makes a sound of its own.
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            // Deliberately not setSilent(true): a silent notification is kept from peeking
            // whatever its importance, which can also keep its full-screen intent from launching.
            // The channel itself is silent (no sound, no vibration), so nothing is heard either
            .setOngoing(false)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setTimeoutAfter(TIMEOUT_MS)
            .setContentIntent(pendingIntent(context))
            .setFullScreenIntent(pendingIntent(context), true)
            .build()
        val manager = context.getSystemService(NotificationManager::class.java)
            ?: return false
        val posted = runCatching {
            // Cancel first: an update to a live notification does
            // not relaunch its full-screen intent, a fresh post does.
            manager.cancel(NOTIFICATION_ID)
            manager.notify(NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
        if (!posted) lastBlocked = blocked(context)
        return posted
    }

    /** Takes the ambient notification down: unlock, pause, stop. */
    fun cancel(context: Context) {
        runCatching {
            context.getSystemService(NotificationManager::class.java)
                ?.cancel(NOTIFICATION_ID)
        }
    }

    /** The extra lock-screen switch this phone's maker is known to keep, as a string resource.
     * Matched on the manufacturer the build reports; the generic line covers everyone else. */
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

    /** Long enough to launch, short enough not to linger in the shade. */
    private const val TIMEOUT_MS = 60_000L
}
