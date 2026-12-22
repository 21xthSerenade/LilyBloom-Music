package com.lilybloom.music.data.presence

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import java.util.UUID

/** Counts this phone toward the live open-app figure while LilyBloom Music is on screen. Playing in
 * the background with the app closed does not count. */
object AndroidPresence {

    /** Call once from [Application.onCreate], on the main thread. */
    fun install(app: Application) {
        // Session-scoped rather than persisted: the public open-app count only needs to
        // distinguish concurrent sessions, and a per-process UUID cannot link a user's launches
        // across restarts.
        val presence = Presence(PresencePlatform.Android, UUID.randomUUID().toString(), enabled = false)
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = presence.setOpen(true)
            override fun onStop(owner: LifecycleOwner) = presence.setOpen(false)
        })
    }
}
