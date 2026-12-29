package com.lilybloom.music.ui.onboarding

import com.lilybloom.music.ui.components.LilyMotion
import com.lilybloom.music.ui.components.IosAlertDialog
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationSource
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.R
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.components.SUPPORTED_LANGUAGES
import com.lilybloom.music.ui.components.applyAppLanguageAndRestart
import com.lilybloom.music.ui.components.applyFollowSystemAndRestart

/** The two welcome pages: a name for Listen Together, then the YouTube sign-in. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    signedIn: Boolean,
    initialName: String,
    /** Saves the party name. */
    onNameChosen: (String) -> Unit,
    /** Opens the Google sign-in. */
    onSignIn: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var page by rememberSaveable { mutableIntStateOf(PAGE_NAME) }
    var name by rememberSaveable { mutableStateOf(initialName) }
    val focusManager = LocalFocusManager.current
    var showLanguagePicker by remember { mutableStateOf(false) }
    var showFaq by remember { mutableStateOf(false) }

    BackHandler(enabled = page == PAGE_CONNECT) { page = PAGE_NAME }
    LaunchedEffect(signedIn, page) {
        if (signedIn && page == PAGE_CONNECT) onFinish()
    }

    val density = LocalDensity.current
    val imeCurrent = WindowInsets.ime.getBottom(density)
    val imeSource = WindowInsets.imeAnimationSource.getBottom(density)
    val imeTarget = WindowInsets.imeAnimationTarget.getBottom(density)
    val imeMax = maxOf(imeSource, imeTarget, imeCurrent)
    val imeFraction = if (imeMax > 0) (imeCurrent.toFloat() / imeMax).coerceIn(0f, 1f) else 0f
    val imeBottomDp = with(density) { imeCurrent.toDp() }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .onboardingCloudBackground()
            .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } },
    ) {

        var tallestRoot by remember { mutableStateOf(maxHeight) }
        if (maxHeight > tallestRoot) {
            SideEffect { tallestRoot = maxHeight }
        }
        val resizedBy = (tallestRoot - maxHeight).coerceAtLeast(0.dp)
        val effectiveImePadding = (imeBottomDp - resizedBy).coerceAtLeast(0.dp)

        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState > initialState
                val slide = LilyMotion.smooth<IntOffset>()
                (slideInHorizontally(slide) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(320, 100)))
                    .togetherWith(
                        slideOutHorizontally(slide) { if (forward) -it / 3 else it / 3 } + fadeOut(tween(200)),
                    )
            },
            label = "onboardingPage",
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(bottom = effectiveImePadding),
        ) { shown ->
            OnboardingPage {
                when (shown) {
                    PAGE_NAME -> NamePage(
                        imeFraction = imeFraction,
                        name = name,
                        onNameChange = { name = it.take(NAME_LIMIT) },
                        onSkip = {
                            focusManager.clearFocus()
                            if (signedIn) onFinish() else page = PAGE_CONNECT
                        },
                        onNext = next@{
                            val chosen = name.trim()
                            if (chosen.isEmpty()) return@next
                            focusManager.clearFocus()
                            onNameChosen(chosen)
                            if (signedIn) onFinish() else page = PAGE_CONNECT
                        },
                    )
                    else -> ConnectPage(
                        onBack = { page = PAGE_NAME },
                        onSignIn = onSignIn,
                        onSkip = onFinish,
                    )
                }
            }
        }

        Row(
            Modifier
                .align(Alignment.TopEnd)
                .systemBarsPadding()
                .padding(top = 12.dp, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TopRoundButton(
                contentDescription = stringResource(R.string.app_language),
                onClick = { showLanguagePicker = true },
            ) {
                Icon(
                    imageVector = SfIcons.Language,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            TopRoundButton(
                contentDescription = stringResource(R.string.welcome_faq_title),
                onClick = { showFaq = true },
            ) {
                Text(
                    text = "?",
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.W700,
                    color = Color.White,
                )
            }
        }

        if (showLanguagePicker) {
            WelcomeLanguageDialog(onDismiss = { showLanguagePicker = false })
        }
        if (showFaq) {
            IosAlertDialog(
                onDismissRequest = { showFaq = false },
                title = { Text(stringResource(R.string.welcome_faq_title)) },
                text = {
                    Text(
                        text = stringResource(R.string.welcome_faq_body),
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                    )
                },
                confirmButton = {
                    TextButton(onClick = { showFaq = false }) {
                        Text(stringResource(R.string.close))
                    }
                },
            )
        }
    }
}

@Composable
private fun TopRoundButton(
    contentDescription: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Early language picker on the welcome screen. */
@Composable
private fun WelcomeLanguageDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    IosAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.app_language)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.follow_system),
                    style = MaterialTheme.typography.bodyLarge,
                    fontSize = 16.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { applyFollowSystemAndRestart(context) }
                        .padding(vertical = 10.dp),
                )
                SUPPORTED_LANGUAGES.forEach { language ->
                    Text(
                        text = language.endonym,
                        style = MaterialTheme.typography.bodyLarge,
                        fontSize = 16.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { applyAppLanguageAndRestart(context, language.tag) }
                            .padding(vertical = 10.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
