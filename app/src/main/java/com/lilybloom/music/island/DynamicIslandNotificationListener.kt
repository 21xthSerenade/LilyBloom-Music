package com.lilybloom.music.island

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.lilybloom.music.lockscreen.AmbientNotifications

/**
 * The bridge between [DynamicIslandNotificationListener] and the island.
 *
 * The listener is a system-bound service with its own lifecycle, so it cannot
 * be handed a reference to the island; instead the island registers one
 * callback while it runs and the listener invokes it. Nothing is queued: a
 * notification that arrives while the island is off has nothing to fold.
 */
internal object DynamicIslandNotificationSignal {

    @Volatile
    var onNotificationPosted: (() -> Unit)? = null
}

/**
 * Optional notification access for one job: when another app posts a
 * notification, the expanded island folds back into its pill so the two do
 * not collide at the top of the screen.
 *
 * This is strictly opt-in from the island's Settings section. Android offers
 * no lighter way to learn that a notification arrived, so without this
 * access the island simply stays as it is when a notification lands; every
 * other part of the island, and of the app, works exactly the same. The
 * listener reads nothing from the notifications it hears about: not their
 * text, not their sender, only that one was posted by another app.
 *
 * The same grant also feeds the ambient lock-screen player's row of
 * notification icons ([AmbientNotifications]): the package names with a
 * live notification, nothing about their contents. One optional access,
 * two optional extras, neither of them a gate on anything.
 */
class DynamicIslandNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        publishAmbientIcons()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        publishAmbientIcons()
    }

    /**
     * The active set, as the ambient player draws it: other apps only,
     * group summaries folded into the notification they summarise.
     * Guarded because the active set is only readable while connected,
     * and a throw here would take the island's signal down with it.
     */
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
        // Our own playback notification reposts as the track changes; folding
        // the island for it would fold it for the music it exists to show.
        if (sbn == null || sbn.packageName == packageName) return
        // A group summary rides along with the notification it summarises, so
        // counting it too would only fold an already folded island.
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
