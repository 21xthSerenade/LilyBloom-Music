package com.lilybloom.music.island

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.lilybloom.music.lockscreen.AmbientNotifications

/** The bridge between [DynamicIslandNotificationListener] and the island. */
internal object DynamicIslandNotificationSignal {

    @Volatile
    var onNotificationPosted: (() -> Unit)? = null
}

/** Optional notification access for one job: when another app posts a notification. */
class DynamicIslandNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        publishAmbientIcons()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        publishAmbientIcons()
    }

    /** The active set, as the ambient player draws it: other apps only. */
    private fun publishAmbientIcons() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        AmbientNotifications.publish(
            this,
            active
                .filter { it.packageName != packageName }
                .filter {
                    it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY == 0
                }
                .sortedBy { it.postTime }
                .map { it.packageName },
        )
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        publishAmbientIcons()
        if (sbn == null || sbn.packageName == packageName) return
        if (sbn.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY != 0) return
        DynamicIslandNotificationSignal.onNotificationPosted?.invoke()
    }

    companion object {
        /** Whether the listener has granted this app notification access. */
        fun isEnabled(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context)
                .contains(context.packageName)

        /** The system screen where notification access is granted or refused. */
        fun settingsIntent(context: Context): Intent =
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).apply {
                    putExtra(
                        Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                        ComponentName(context, DynamicIslandNotificationListener::class.java)
                            .flattenToString(),
                    )
                }
            } else {
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            }
    }
}
