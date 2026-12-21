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
 * notification.
 *
 * This is the only automatic door while the accessibility and
 * notification-listener services stay undeclared in the manifest
 * (the Play Protect trial): nothing else may launch the player
 * over the keyguard, so this notification, its channel and the
 * full-screen allowance below have to be right on their own.
 *
 * That intent rides on its own notification, never on the media
 * notification. The media card is the ongoing playback surface and
 * stays on its quiet channel; borrowing it for ambient meant raising
 * the whole playback channel, mutating a notification Media3 owns,
 * and re-posting the same card hoping the system treated the update
 * as a fresh alert. The ambient notification is separate in every
 * way that matters: its own channel at IMPORTANCE_HIGH (a
 * full-screen intent on anything quieter is not launched), silent —
 * no sound, no vibration, no badge — category alarm, the one
 * category beside calls the platform still launches full-screen,
 * and not ongoing, so it can be swiped away and times out on its
 * own. It is posted only while music plays on a locked phone or
 * with the screen off, and cancelled on unlock, pause and stop, so
 * in the hand it never heads-up over anything.
 *
 * A notification that is merely updated does not launch its
 * full-screen intent again. Locking the phone posts no new
 * notification by itself, so the playback service cancels and
 * re-posts this one on SCREEN_OFF and on waking to the keyguard:
 * cancel plus a fresh post is a new alert, and the system launches
 * it. Once per track per lock, so tapping ambient away is respected
 * until the next track, the next lock, or the next press of play.
 *
 * Android 14 took the permission back: `USE_FULL_SCREEN_INTENT` is no
 * longer granted at install outside calling and alarm apps, and the
 * listener has to allow it on a system screen
 * ([Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT]). [canUse] is
 * that check, and [alertsAllowed] is the matching notification
 * check — notifications allowed and this channel still at High,
 * because a listener who lowered it has turned the automatic
 * appearance off. Settings shows both states and explains either
 * one in a popup when the ambient switch is turned on without it.
 * Refusing costs only the automatic appearance — the widget button
 * still opens the player, and playback and the media card are
 * untouched either way. It is an extra, never a gate.
 *
 * Some OEM lock screens add a second, per-app switch of their own
 * ("Show on Lock screen" and friends) that no API can read.
 * [oemGuidanceRes] names the one this phone's maker is known to
 * hide, for the popup and the Settings footer; where the maker is
 * not recognised it says where such a switch usually lives.
 */
object AmbientFullScreen {

    /**
     * Why the automatic appearance would not happen right now, in the
     * order the listener can fix it. Settings names the exact state
     * instead of a generic off, and [post] records it in
     * [lastBlocked] rather than failing silently.
     */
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

    /**
     * The reason the last [post] attempt did not alert, or [Blocked.NONE]
     * after a post that went out. Read by Settings so a blocked ambient
     * is a named state with a way out, never a silent absence.
     */
    @Volatile
    var lastBlocked: Blocked = Blocked.NONE
        private set

    /**
     * The ambient channel: high importance, silent. See
     * [ensureChannel].
     *
     * v2, not v1: a channel whose importance was set to none
     * keeps that state when the same id is created again, and
     * creating it at High cannot raise it back — the listener's
     * (or a restored) block wins over the importance asked for.
     * That is how a fresh install could arrive with the ambient
     * category already blocked and its system toggle off, with
     * nothing the app created ever able to turn it on. A new id
     * starts from the importance it is created with, so v2 is
     * born at High; [ensureChannel] removes v1 so Settings does
     * not carry the dead, blocked row beside the live one.
     */
    const val CHANNEL_ID = "lilybloom_ambient_v2"

    /** The blocked predecessor [ensureChannel] removes. */
    private const val LEGACY_CHANNEL_ID = "lilybloom_ambient_v1"

    /** The ambient notification's own id, never the media card's. */
    const val NOTIFICATION_ID = 0xA11C

    /**
     * True while [AmbientActivity] is resumed. Posting a full-screen
     * intent over a player that is already up would only stack a
     * second alert in the shade for the same screen, and re-posting
     * on SCREEN_OFF while it is up would fight a listener who just
     * pressed the power button. The activity sets and clears it.
     */
    @Volatile
    var isShowing: Boolean = false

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

    /**
     * Creates the ambient channel at IMPORTANCE_HIGH and silent,
     * and removes the legacy v1 channel. Creating a channel that
     * already exists changes nothing the listener set in system
     * settings — importance included — so calling this on every
     * enable and every post is safe and never raises a channel
     * the listener deliberately lowered. It is also the migration:
     * the first call after the v2 bump creates the fresh High
     * channel and deletes the remembered-blocked v1, so no
     * separate upgrade step has to run before ambient can alert.
     */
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

    /**
     * Whether the ambient notification can alert at all: app
     * notifications allowed and this channel still at High. A
     * channel the listener lowered or silenced in system settings
     * reports false here, which is exactly the state Settings
     * should name instead of leaving ambient silently absent.
     */
    fun alertsAllowed(context: Context): Boolean =
        channelBlocked(context) == Blocked.NONE

    /**
     * The notification half of the blocked state, exactly: notifications
     * off, the channel missing, blocked, or merely too quiet are
     * different fixes on different system screens, so they are reported
     * as different states. A missing channel is not "allowed" — it only
     * becomes ready once [ensureChannel] has created it at High, which
     * turning ambient on does before this is read.
     */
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

    /**
     * The whole blocked state: the channel first, then the Android 14
     * full-screen allowance, so the guide walks the listener through
     * the fixes in the order they unblock each other.
     */
    fun blocked(context: Context): Blocked {
        val channel = channelBlocked(context)
        if (channel != Blocked.NONE) return channel
        return if (canUse(context)) Blocked.NONE else Blocked.FULL_SCREEN_NOT_ALLOWED
    }

    /**
     * The system screen that can fix the current notification
     * state. App notifications off entirely is fixed on the app's
     * notification screen — the channel page cannot grant what
     * the app-level switch (or the Android 13 permission behind
     * it) has not, and sending the listener there left them
     * staring at a category toggle that stayed off. A blocked or
     * quiet channel, with app notifications on, is fixed on the
     * channel's own page. The channel is ensured first so that
     * page is the live v2 channel at High, never a missing or
     * legacy row. Every guide and status row routes through
     * here, so they all land on the screen that matches the
     * state [blocked] just named.
     */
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

    /**
     * The intent the notification carries. SingleTop on the activity
     * means a second delivery while ambient is already up is a
     * no-op rather than a second copy of the screen.
     */
    /**
     * The launch itself, shared by the notification, the watcher and
     * the widgets' ambient buttons. Ambient carries an empty task
     * affinity in the manifest, so NEW_TASK lands it in a task of
     * its own — never stacked on the app's task — and CLEAR_TOP
     * reuses the one ambient screen if it is already up. Closing
     * ambient then removes its task cleanly and reveals whatever
     * was in front before the phone locked.
     */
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

    /**
     * Cancels and re-posts the ambient notification so the system
     * treats it as a fresh alert and launches its full-screen
     * intent. The caller owns the conditions and the de-duplication
     * (once per track per lock), because only it sees the playback
     * sequence; this owns the notification itself. Returns whether
     * anything was posted.
     */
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
            // Deliberately not setSilent(true): a silent notification
            // is kept from peeking whatever its importance, which
            // can also keep its full-screen intent from launching.
            // The channel itself is silent (no sound, no vibration),
            // so nothing is heard either way.
            // Not the media card: not ongoing, swipeable, and gone
            // on its own once it has done its one job.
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

    /** Long enough to launch, short enough not to linger in the shade. */
    private const val TIMEOUT_MS = 60_000L
}
