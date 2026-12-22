package com.lilybloom.music.data

import android.content.Context
import androidx.startup.Initializer
import com.lilybloom.music.data.settings.TvSettings
import com.lilybloom.music.ui.player.CanvasPlaybackLimits
import com.lilybloom.music.ui.tv.DeviceType

/** Runs once at process start, before any activity or the playback service. */
class TvStartup : Initializer<Unit> {
    override fun create(context: Context) {
        TvSettings.init(context)
        TvUsbMusic.install()
        if (DeviceType.isTv(context)) CanvasPlaybackLimits.maxFrameRate = 24
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}
