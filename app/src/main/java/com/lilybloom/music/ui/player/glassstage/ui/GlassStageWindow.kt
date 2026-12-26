package com.lilybloom.music.ui.player

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

@Composable
internal fun rememberGlassStagePrefs(context: Context): SharedPreferences {
    return remember {
    val current = context.getSharedPreferences("glass_stage", Context.MODE_PRIVATE)
    if (!current.contains("source")) {
        val old = context.getSharedPreferences("glass_card", Context.MODE_PRIVATE)
        if (old.all.isNotEmpty()) {
            val editor = current.edit()
            old.all.forEach { (key, value) ->
                when (value) {
                    is String -> editor.putString(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                }
            }
            editor.apply()
        }
    }
    current
    }
}

internal class GlassStageWindowActions(
    val exitToPortrait: () -> Unit,
    val classicLandscape: () -> Unit,
    val dismissSheet: () -> Unit,
)

@Composable
internal fun rememberGlassStageWindow(
    context: Context,
    prefs: SharedPreferences,
    stage: GlassStageStage,
    sheetOrigin: GlassStageMode,
    showModeMenu: Boolean,
    showModelConfirm: Boolean,
    photo: GlassStagePhoto,
    onClose: () -> Unit,
    onClassic: () -> Unit,
    setLastMode: (GlassStageMode) -> Unit,
    setShowModeMenu: (Boolean) -> Unit,
    setShowModelConfirm: (Boolean) -> Unit,
    setStage: (GlassStageStage) -> Unit,
    cancelDepthModelDownload: (Boolean) -> Unit,
    cancelSetup: () -> Unit,
): GlassStageWindowActions {
    val activity = remember(context) { context.findGlassStageActivity() }
    val originalOrientation = remember(activity) { activity?.requestedOrientation }
    var exiting by remember { mutableStateOf(false) }
    fun forceOrientation(landscape: Boolean) {
        activity?.requestedOrientation = if (landscape) {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }
    fun exitToPortrait() {
        val outcome = playerModeSelection(GlassStageMode.Portrait)
        setLastMode(outcome.mode)
        // Persist before unmount, or the next expand reopens Glass Stage.
        prefs.edit().putString("last_mode", outcome.mode.name).apply()
        exiting = true
        forceOrientation(landscape = outcome.landscape)
        onClose()
    }
    fun classicLandscape() {
        val outcome = playerModeSelection(GlassStageMode.Classic)
        setLastMode(outcome.mode)
        prefs.edit().putString("last_mode", outcome.mode.name).apply()
        exiting = true
        forceOrientation(landscape = outcome.landscape)
        onClassic()
    }
    fun dismissSheet() {
        // Cancelling returns to the mode the sheet was opened from
        // and writes nothing: the remembered mode and the forced
        // orientation are exactly what they were before it opened.
        exiting = true
        when (playerModeSheetDismiss(sheetOrigin).mode) {
            GlassStageMode.Classic -> onClassic()
            else -> onClose()
        }
    }
    DisposableEffect(stage) {
        if (stage != GlassStageStage.Display) forceOrientation(landscape = true)
        onDispose { }
    }
    val hostView = LocalView.current
    DisposableEffect(activity, hostView, stage) {
        // The player lives in a bottom-sheet dialog window; hiding only the
        // activity bars leaves that window's status bar visible.
        val windows = listOfNotNull(
            activity?.window,
            (hostView.parent as? DialogWindowProvider)?.window,
        ).distinct()
        val controllers = windows.map {
            WindowCompat.getInsetsController(it, it.decorView).apply {
                systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            controllers.forEach { it.show(WindowInsetsCompat.Type.systemBars()) }
        }
    }
    DisposableEffect(activity) {
        onDispose {
            if (!exiting) {
                originalOrientation?.let { activity?.requestedOrientation = it }
            }
        }
    }

    BackHandler {
        // Popup and menu close first; Back never exits past them.
        when (glassStageBackAction(
            showModeMenu = showModeMenu,
            showModelConfirm = showModelConfirm,
            modelDownloading = photo.modelDownloading,
            hasModelNotice = photo.modelNotice != null,
            stage = stage,
        )) {
            // Dismiss only: declining is the Cancel button's meaning.
            GlassStageBackAction.DismissModelConfirm -> setShowModelConfirm(false)
            // Back stops the download without refusing it for good.
            GlassStageBackAction.CancelModelDownload ->
                cancelDepthModelDownload(false)
            GlassStageBackAction.DismissModelNotice -> {
                if (photo.modelNotice ==
                    com.lilybloom.music.R.string.glass_stage_depth_blur_fallback
                ) {
                    acknowledgeGlassStageFallbackNotice(context, photo)
                }
                photo.modelNotice = null
            }
            GlassStageBackAction.CloseModeMenu -> setShowModeMenu(false)
            GlassStageBackAction.CancelSetup -> cancelSetup()
            GlassStageBackAction.ReturnToSetup -> setStage(GlassStageStage.Setup)
            GlassStageBackAction.Exit -> {
                // Back on the mode sheet cancels it, staying in the mode
                // it was opened from; Back on Glass Stage itself exits.
                if (stage == GlassStageStage.Display) {
                    dismissSheet()
                } else {
                    exitToPortrait()
                }
            }
        }
    }

    return GlassStageWindowActions(::exitToPortrait, ::classicLandscape, ::dismissSheet)
}
