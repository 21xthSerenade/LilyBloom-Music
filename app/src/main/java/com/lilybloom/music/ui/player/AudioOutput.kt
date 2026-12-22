package com.lilybloom.music.ui.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.playback.AudioOutputStatus
import com.lilybloom.music.playback.AudioRouting
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The outputs this phone can play music through, kept current while on screen. Several sources,
 * because no one of them is both early and correct. */
@Composable
internal fun rememberAndroidAudioOutputs(): List<AudioOutputDevice> {
    val context = LocalContext.current
    val manager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    // Read here as well as observed, so a device that comes back with a new id
    // while this is on screen re-marks the active row without waiting for a
    // broadcast that has already been and gone.
    val selectedId by AudioRouting.selectedId.collectAsStateWithLifecycle()
    var outputs by remember(manager) { mutableStateOf(AudioRouting.outputs(manager)) }

    val pipelineActiveId by remember {
        AudioOutputStatus.current.map { it.activeDeviceId }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = AudioOutputStatus.current.value.activeDeviceId)

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(manager, selectedId, lifecycle) {
        fun refresh() {
            outputs = AudioRouting.outputs(manager)
        }
        refresh()

        // Back from the Bluetooth permission prompt (or from Android's own
        // settings) the same devices can suddenly say what they are — see
        // [AudioRouting.formOf] — with no device event to announce it.
        val resumeObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycle.addObserver(resumeObserver)

        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        // Now, and again once the framework has caught up with itself.
        fun refreshSoon() {
            refresh()
            SETTLE_MS.forEach { delay -> handler.postDelayed(::refresh, delay) }
        }

        val deviceCallback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = refreshSoon()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = refreshSoon()
        }
        manager.registerAudioDeviceCallback(deviceCallback, handler)

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = refreshSoon()
        }
        val filter = IntentFilter().apply {
            // First out of the gate when an output disappears.
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            addAction(AudioManager.ACTION_HEADSET_PLUG)
            addAction(AudioManager.ACTION_HDMI_AUDIO_PLUG)
            addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(receiver, filter)
        }

        onDispose {
            lifecycle.removeObserver(resumeObserver)
            manager.unregisterAudioDeviceCallback(deviceCallback)
            runCatching { context.unregisterReceiver(receiver) }
            handler.removeCallbacksAndMessages(null)
        }
    }

    // Only overridden once the pipeline has named a device this list actually
    // has a row for — early in the service's life, before anything has been
    // resolved once, [pipelineActiveId] is null and the list keeps the answer
    // [AudioRouting.outputs] already marked.
    return remember(outputs, pipelineActiveId) {
        if (pipelineActiveId != null && outputs.any { it.id == pipelineActiveId }) {
            outputs.map { it.copy(isActive = it.id == pipelineActiveId) }
        } else {
            outputs
        }.map { it.toOutputDevice() }
    }
}

private fun AudioRouting.Device.toOutputDevice() = AudioOutputDevice(
    id = id,
    name = name,
    kind = when (kind) {
        AudioRouting.Kind.PHONE -> AudioOutputKind.PHONE
        AudioRouting.Kind.WIRED -> AudioOutputKind.WIRED
        AudioRouting.Kind.USB -> AudioOutputKind.USB
        AudioRouting.Kind.BLUETOOTH -> AudioOutputKind.BLUETOOTH
        AudioRouting.Kind.HDMI -> AudioOutputKind.HDMI
        AudioRouting.Kind.OTHER -> AudioOutputKind.OTHER
    },
    isActive = isActive,
    form = when (form) {
        AudioRouting.Form.UNKNOWN -> BluetoothForm.UNKNOWN
        AudioRouting.Form.BUDS -> BluetoothForm.BUDS
        AudioRouting.Form.HEADPHONES -> BluetoothForm.HEADPHONES
        AudioRouting.Form.SPEAKER -> BluetoothForm.SPEAKER
        AudioRouting.Form.CAR -> BluetoothForm.CAR
    },
)

/** When to look again after something changed, in milliseconds. */
private val SETTLE_MS = longArrayOf(350L, 1_200L, 2_500L)

/** Opens the output picker, asking for the Bluetooth permission the first time. */
@Composable
internal fun rememberAndroidOutputPicker(onOpen: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> if (granted) onOpen() }
    return {
        if (bluetoothNamesAllowed(context)) onOpen() else ask.launch(BLUETOOTH_CONNECT)
    }
}

private fun bluetoothNamesAllowed(context: Context): Boolean =
    Build.VERSION.SDK_INT < 31 ||
        ContextCompat.checkSelfPermission(context, BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

private const val BLUETOOTH_CONNECT = "android.permission.BLUETOOTH_CONNECT"
