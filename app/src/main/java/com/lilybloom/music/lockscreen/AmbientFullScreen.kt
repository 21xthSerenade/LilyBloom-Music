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

    /** Why the automatic appearance would not happen right now. */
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

    /** The reason the last [post] attempt did not alert. */
    @Volatile
    var lastBlocked: Blocked = Blocked.NONE
        private set

    /** The ambient channel: high importance, silent. */
    const val CHANNEL_ID = "lilybloom_ambient_v2"

    /** The blocked predecessor [ensureChannel] removes. */
    private const val LEGACY_CHANNEL_ID = "lilybloom_ambient_v1"

    /** The ambient notification's own id, never the media card's. */
    const val NOTIFICATION_ID = 0xA11C

    /** True while [AmbientActivity] is resumed. */
    @Volatile
    var isShowing: Boolean = false

    /** Whether the system will honour a full-screen intent from this app right now. */
    fun canUse(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager?.canUseFullScreenIntent() == true
    }

    /** The system screen where the Android 14 allowance is flipped, opened on this app. */
    fun settingsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < 34) return null
        return Intent(
            Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
            Uri.parse("package:${context.packageName}"),
        )
    }

    /** Creates the ambient channel at IMPORTANCE_HIGH and silent. */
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

    /** Whether the ambient notification can alert at all. */
    fun alertsAllowed(context: Context): Boolean =
        channelBlocked(context) == Blocked.NONE

    /** The notification half of the blocked state, exactly: notifications off. */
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

    /** The whole blocked state: the channel first, then the Android 14 full-screen allowance. */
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

    /** The intent the notification carries. */
    /** The launch itself, shared by the notification. */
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

    /** Cancels and re-posts the ambient notification so the system treats it as a fresh alert. */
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
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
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

    /** The extra lock-screen switch this phone's maker is known to keep, as a string resource. */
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
