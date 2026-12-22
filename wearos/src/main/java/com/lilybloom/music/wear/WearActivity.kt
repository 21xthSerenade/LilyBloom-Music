package com.lilybloom.music.wear

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.lilybloom.music.wear.data.SelfUpdate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.wear.ambient.AmbientLifecycleObserver
import com.lilybloom.music.wear.ui.Ambient
import com.lilybloom.music.wear.ui.LocalAmbient
import com.lilybloom.music.wear.data.PhoneLink
import com.lilybloom.music.wear.ui.LilyBloomWearTheme
import com.lilybloom.music.wear.ui.WearApp

class WearViewModel(app: Application) : AndroidViewModel(app) {
    /** Outlives a rotation-less recreate (theme, locale) so the last state stays drawn. */
    val link = PhoneLink(app, viewModelScope)

    override fun onCleared() = link.stop()
}

class WearActivity : ComponentActivity() {

    private val model: WearViewModel by viewModels()

    private val ambient = mutableStateOf(Ambient())

    /** Always-on. */
    private val ambientObserver by lazy {
        AmbientLifecycleObserver(
            this,
            object : AmbientLifecycleObserver.AmbientLifecycleCallback {
                override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
                    ambient.value = Ambient(
                        active = true,
                        burnInProtection = ambientDetails.burnInProtectionRequired,
                        lowBit = ambientDetails.deviceHasLowBitAmbient,
                    )
                }

                override fun onUpdateAmbient() {
                    ambient.value = ambient.value.copy(tick = ambient.value.tick + 1)
                }

                override fun onExitAmbient() {
                    ambient.value = Ambient()
                }
            },
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(ambientObserver)
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
        lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) = model.link.start()
                override fun onStop(owner: LifecycleOwner) = model.link.stop()
            },
        )
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                SelfUpdate.pendingConfirm.filterNotNull().collect { confirm ->
                    SelfUpdate.pendingConfirm.value = null
                    runCatching { startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }
        }
        setContent {
            LilyBloomWearTheme {
                CompositionLocalProvider(LocalAmbient provides ambient.value) {
                    WearApp(model.link)
                }
            }
        }
    }
}
