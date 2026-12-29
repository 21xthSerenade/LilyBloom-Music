package com.lilybloom.music

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.floating.FloatingGuideRequest
import com.lilybloom.music.floating.FloatingSettingsRequest
import com.lilybloom.music.floating.FloatingLyricsController
import com.lilybloom.music.island.DynamicIslandController
import com.lilybloom.music.data.listentogether.JamInviteLink
import com.lilybloom.music.data.songguess.ParsedGuessInvite
import com.lilybloom.music.data.songguess.SongGuessInvite
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.handleDacVolumeKey
import com.lilybloom.music.playback.MusicLink
import com.lilybloom.music.playback.PlayerDeepLink
import com.lilybloom.music.ui.components.LocalAppBackdrop
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.LiquidBubbleGlassSliderThumbRenderer
import com.lilybloom.music.ui.components.liquidGlass
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.player.LocalLiquidGlassSliderEnabled
import com.lilybloom.music.ui.player.LocalLiquidBubbleGlassSliderRenderer
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lilybloom.music.ui.splash.SplashAnimation
import com.lilybloom.music.ui.theme.LilyBloomTheme
import com.lilybloom.music.ui.theme.lilyBackdropColors
import com.lilybloom.music.ui.theme.SystemBarIcons
import com.lilybloom.music.ui.theme.effectiveDarkTheme
import com.lilybloom.music.ui.utils.rememberIosOverscrollFactory
import com.lilybloom.music.ui.performance.resolvePerformanceDisplayMode
import com.lilybloom.music.ui.performance.resolvePerformanceRefreshRate

class MainActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.lilybloom.music.AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { it.remove() }
        }
        enableEdgeToEdge()
        PlayerDeepLink.consume(intent)
        if (FloatingGuideRequest.consume(intent)) {
            FloatingLyricsController.setEnabled(this, true)
        }
        FloatingSettingsRequest.consume(intent)
        JamInviteLink.consume(intent)
        SongGuessInvite.consume(intent)
        MusicLink.consume(intent)
        window.decorView.post {
            DynamicIslandController.ensureStarted(this)
            FloatingLyricsController.ensureStarted(this)
        }
        setContent {
            val theme by AppSettings.themeMode.collectAsStateWithLifecycle()
            val appFont by AppSettings.appFont.collectAsStateWithLifecycle()
            val highPerformance by AppSettings.highPerformanceMode.collectAsStateWithLifecycle()
            val liquidGlassEnabled by AppSettings.liquidGlass.collectAsStateWithLifecycle()
            val iosOverscrollFactory = rememberIosOverscrollFactory()
            val performanceRefreshRate by AppSettings.performanceRefreshRate.collectAsStateWithLifecycle()
            val composeView = LocalView.current
            DisposableEffect(highPerformance, performanceRefreshRate, composeView) {
                // Apply now, again once the view attaches (its display can
                // still be null during the first composition), and again
                // when the display itself changes. The signature guard
                // keeps a mode switch we asked for from re-applying in a
                // loop, while a new display still gets the request.
                var appliedSignature: String? = null
                fun applyIfChanged() {
                    val signature = performanceModeSignature(
                        highPerformance, performanceRefreshRate, composeView,
                    )
                    if (signature != appliedSignature) {
                        appliedSignature = signature
                        applyPerformanceMode(
                            highPerformance, performanceRefreshRate, composeView,
                        )
                    }
                }
                applyIfChanged()
                val attachListener = object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(view: View) = applyIfChanged()
                    override fun onViewDetachedFromWindow(view: View) = Unit
                }
                composeView.addOnAttachStateChangeListener(attachListener)
                val displayManager = getSystemService(DisplayManager::class.java)
                val displayListener = object : DisplayManager.DisplayListener {
                    override fun onDisplayAdded(displayId: Int) = Unit
                    override fun onDisplayRemoved(displayId: Int) = Unit
                    override fun onDisplayChanged(displayId: Int) {
                        if (displayId == composeView.display?.displayId) {
                            applyIfChanged()
                        }
                    }
                }
                displayManager?.registerDisplayListener(
                    displayListener,
                    android.os.Handler(android.os.Looper.getMainLooper()),
                )
                onDispose {
                    composeView.removeOnAttachStateChangeListener(attachListener)
                    displayManager?.unregisterDisplayListener(displayListener)
                }
            }
            val effectiveDarkTheme = effectiveDarkTheme(theme, isSystemInDarkTheme())
            // System bars follow the effective theme from the first frame,
            // including while only the splash is showing.
            SystemBarIcons(dark = !effectiveDarkTheme)
            LilyBloomTheme(darkTheme = effectiveDarkTheme, font = appFont) {
                val windowBackground = MaterialTheme.colorScheme.background
                val paintBackdrop: ContentDrawScope.() -> Unit =
                    remember(windowBackground, effectiveDarkTheme) {
                        {
                            drawRect(
                                androidx.compose.ui.graphics.Brush.linearGradient(
                                    lilyBackdropColors(effectiveDarkTheme),
                                ),
                            )
                            drawContent()
                        }
                    }
                val appBackdrop = rememberLayerBackdrop(onDraw = paintBackdrop)
                CompositionLocalProvider(
                    LocalOverscrollFactory provides iosOverscrollFactory,
                    LocalLiquidGlassEnabled provides liquidGlassEnabled,
                    LocalLiquidGlassSliderEnabled provides (liquidGlassEnabled && isGlassSupported()),
                    LocalLiquidBubbleGlassSliderRenderer provides { thumbModifier, interaction ->
                        LiquidBubbleGlassSliderThumbRenderer(thumbModifier, interaction)
                    },
                    LocalAppBackdrop provides appBackdrop,
                ) {
                BoxWithConstraints(
                    Modifier
                        .fillMaxSize()
                        .background(windowBackground),
                ) {
                    var splashShown by rememberSaveable { mutableStateOf(true) }
                    var appStarted by rememberSaveable { mutableStateOf(false) }
                    if (appStarted || !splashShown) {
                        LilyBloomApp(
                            darkTheme = effectiveDarkTheme,
                            windowWidth = maxWidth,
                            windowHeight = maxHeight,
                            appBackdrop = appBackdrop,
                        )
                    }
                    val reduceAnimation by AppSettings.reduceAnimation
                        .collectAsStateWithLifecycle()
                    if (splashShown) {
                        SplashAnimation(
                            darkTheme = effectiveDarkTheme,
                            reduceAnimation = reduceAnimation,
                            onRevealStart = { appStarted = true },
                            onFinish = {
                                appStarted = true
                                splashShown = false
                            },
                        )
                    }
                }
                }
            }
        }
    }

    /** The volume keys move the DAC's own volume while direct USB output owns it. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        handleDacVolumeKey(event) || super.dispatchKeyEvent(event)

    /**
     * What [applyPerformanceMode] would request right now, so display
     * changes that do not alter the request do not re-apply it.
     */
    private fun performanceModeSignature(
        enabled: Boolean,
        refreshRate: Int,
        composeView: View,
    ): String {
        val display = composeView.display
        val resolved = display.resolvePerformanceDisplayMode(refreshRate)
        return listOf(
            enabled,
            display?.displayId,
            resolved?.modeId,
            resolved?.refreshRateHz,
            resolved?.alternativeRate,
        ).joinToString(":")
    }

    /**
     * Requests the selected refresh rate at the current resolution.
     * A mode's primary rate is requested by mode id; a seamless
     * alternative rate of a mode (60/90 Hz on an LTPO panel whose
     * only mode is 120 Hz) is requested as the window's preferred
     * refresh rate instead, because preferredRefreshRate is ignored
     * whenever preferredDisplayModeId is set, so naming the 120 Hz
     * mode left the panel at 120 Hz below API 35, where the per-view
     * frame-rate request does not exist. Android can still cap the
     * result (battery saver, heat, a non-seamless transition), and
     * even a granted 120 Hz mode only feels like 120 when frames fit
     * its budget, which the Settings row shows as requested versus
     * actual. Disabling clears every request so the battery choice
     * is exactly the system default again.
     */
    private fun applyPerformanceMode(enabled: Boolean, refreshRate: Int, composeView: View) {
        val display = composeView.display
        val resolved = display.resolvePerformanceDisplayMode(refreshRate)
        val requestedRate = resolved?.refreshRateHz
            ?: display.resolvePerformanceRefreshRate(refreshRate).toFloat()
        window.attributes = window.attributes.apply {
            preferredDisplayModeId =
                if (enabled && resolved != null && !resolved.alternativeRate) {
                    resolved.modeId
                } else {
                    0
                }
            @Suppress("DEPRECATION")
            preferredRefreshRate =
                if (enabled && (resolved == null || resolved.alternativeRate)) {
                    requestedRate
                } else {
                    0f
                }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.setFrameRatePowerSavingsBalanced(!enabled)
            composeView.requestedFrameRate = if (enabled) {
                requestedRate
            } else {
                View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
            }
        }
    }

    /** The other half of the relay. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        PlayerDeepLink.consume(intent)
        if (FloatingGuideRequest.consume(intent)) {
            FloatingLyricsController.setEnabled(this, true)
        }
        FloatingSettingsRequest.consume(intent)
        JamInviteLink.consume(intent)
        SongGuessInvite.consume(intent)
        MusicLink.consume(intent)
    }
}

/** The floating popup's gear reveals Settings; its composition opens the Floating sub-page. */
@Composable
internal fun FloatingSettingsReveal(onReveal: () -> Unit) {
    val requested by FloatingSettingsRequest.pending.collectAsStateWithLifecycle()
    LaunchedEffect(requested) {
        if (requested) onReveal()
    }
}

/** Invite and floating-gear reveals, kept out of the app composition's method. */
@Composable
internal fun RevealEffects(
    signedIn: Boolean,
    activeJamInviteCode: String?,
    onJamInvite: (String, String?) -> Unit,
    onGuessInvite: (ParsedGuessInvite) -> Unit = {},
    onFloatingSettings: () -> Unit,
    onSignedInInvite: () -> Unit,
) {
    val incomingJamInvite by JamInviteLink.pending.collectAsStateWithLifecycle()
    val incomingGuessInvite by SongGuessInvite.pending.collectAsStateWithLifecycle()
    LaunchedEffect(incomingJamInvite) {
        val invite = incomingJamInvite ?: return@LaunchedEffect
        onJamInvite(invite.code, invite.serverUrl)
        JamInviteLink.handled()
    }
    LaunchedEffect(incomingGuessInvite) {
        val invite = incomingGuessInvite ?: return@LaunchedEffect
        onGuessInvite(invite)
        SongGuessInvite.handled()
    }
    FloatingSettingsReveal(onFloatingSettings)
    LaunchedEffect(signedIn, activeJamInviteCode) {
        if (signedIn && activeJamInviteCode != null) onSignedInInvite()
    }
}
