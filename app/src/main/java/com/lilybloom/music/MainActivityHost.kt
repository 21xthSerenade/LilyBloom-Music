package com.lilybloom.music

import android.content.Context
import android.content.Intent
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
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.handleDacVolumeKey
import com.lilybloom.music.playback.MusicLink
import com.lilybloom.music.playback.PlayerDeepLink
import com.lilybloom.music.ui.components.LocalAppBackdrop
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.liquidGlass
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lilybloom.music.ui.splash.SplashAnimation
import com.lilybloom.music.ui.theme.LilyBloomTheme
import com.lilybloom.music.ui.theme.lilyBackdropColors
import com.lilybloom.music.ui.theme.SystemBarIcons
import com.lilybloom.music.ui.theme.effectiveDarkTheme
import com.lilybloom.music.ui.utils.rememberIosOverscrollFactory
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
            LaunchedEffect(highPerformance, performanceRefreshRate, composeView) {
                applyPerformanceMode(highPerformance, performanceRefreshRate, composeView)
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

    /** Requests a window refresh rate without forcing a display mode or resolution. */
    private fun applyPerformanceMode(enabled: Boolean, refreshRate: Int, composeView: View) {
        val supportedRefreshRate = composeView.display.resolvePerformanceRefreshRate(refreshRate)
        window.attributes = window.attributes.apply {
            preferredRefreshRate = if (enabled) supportedRefreshRate.toFloat() else 0f
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.setFrameRatePowerSavingsBalanced(!enabled)
            composeView.requestedFrameRate = if (enabled) {
                supportedRefreshRate.toFloat()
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
    onFloatingSettings: () -> Unit,
    onSignedInInvite: () -> Unit,
) {
    val incomingJamInvite by JamInviteLink.pending.collectAsStateWithLifecycle()
    LaunchedEffect(incomingJamInvite) {
        val invite = incomingJamInvite ?: return@LaunchedEffect
        onJamInvite(invite.code, invite.serverUrl)
        JamInviteLink.handled()
    }
    FloatingSettingsReveal(onFloatingSettings)
    LaunchedEffect(signedIn, activeJamInviteCode) {
        if (signedIn && activeJamInviteCode != null) onSignedInInvite()
    }
}
