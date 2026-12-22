package com.lilybloom.music.data.presence

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import java.util.UUID

/** Counts this phone toward the live open-app figure while LilyBloom Music is on screen. */
object AndroidPresence {

    /** Call once from [Application.onCreate], on the main thread. */
    fun install(app: Application) {
        val presence = Presence(PresencePlatform.Android, UUID.randomUUID().toString(), enabled = false)
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = presence.setOpen(true)
            override fun onStop(owner: LifecycleOwner) = presence.setOpen(false)
        })
    }
}
