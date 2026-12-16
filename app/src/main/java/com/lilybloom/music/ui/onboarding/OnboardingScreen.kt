package com.lilybloom.music.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationSource
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource as androidPainterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clipToBounds
import kotlin.math.roundToInt
import com.lilybloom.music.R
import com.lilybloom.music.sharedui.resources.Res
import com.lilybloom.music.sharedui.resources.ic_google_g
import org.jetbrains.compose.resources.painterResource
import com.lilybloom.music.ui.icons.LilyBloomIcons
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.components.SUPPORTED_LANGUAGES
import com.lilybloom.music.ui.components.applyAppLanguageAndRestart
import com.lilybloom.music.ui.theme.lilyGradientBackground
import java.util.Locale

/**
 * The two welcome pages: a name for Listen Together, then the YouTube sign-in.
 *
 * Shown once — to new installs and, because the flag it sets is new, to anyone
 * updating from a build without it. The second page is skipped for an account
 * that is already signed in; asking somebody to connect what is connected
 * reads as the app having forgotten them.
 *
 * Always drawn dark, whatever the theme, for the same reason Replay is: the
 * mesh is colour, and white type is what sits on colour.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    signedIn: Boolean,
    initialName: String,
    /** Saves the party name. Called on Next, before the second page. */
    onNameChosen: (String) -> Unit,
    /** Opens the Google sign-in. The caller finishes onboarding once it lands. */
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
    // "Sign in with Google" goes through the app's own sign-in WebView, raised
    // over this page; the account landing is what ends the welcome.
    LaunchedEffect(signedIn, page) {
        if (signedIn && page == PAGE_CONNECT) onFinish()
    }

    // Keyboard fraction bound directly to the IME insets animation: 0 when
    // closed, 1 when fully open, and every intermediate value is the
    // keyboard's own progress, so the header folds and returns in step with
    // the keyboard itself, never on a separate timer that lands late.
    val density = LocalDensity.current
    val imeCurrent = WindowInsets.ime.getBottom(density)
    val imeSource = WindowInsets.imeAnimationSource.getBottom(density)
    val imeTarget = WindowInsets.imeAnimationTarget.getBottom(density)
    val imeMax = maxOf(imeSource, imeTarget, imeCurrent)
    val imeFraction = if (imeMax > 0) (imeCurrent.toFloat() / imeMax).coerceIn(0f, 1f) else 0f
    val navBottom = WindowInsets.navigationBars.getBottom(density)
    // Actual laid-out root height, measured, not constraints: constraints
    // can stay at full-window height even when the window itself has been
    // resized for the keyboard, which is how the form ended up floating
    // far above the keyboard with a huge empty gap in v1.11.1.
    var rootHeightPx by remember { mutableIntStateOf(0) }
    var tallestRootPx by remember { mutableIntStateOf(0) }

    Box(
        modifier
            .fillMaxSize()
            // AMOLED black with the app aurora and fine grain, same as Home.
            .lilyGradientBackground(darkTheme = true)
            // Swallows every touch the pages don't, so nothing reaches the app
            // laid out underneath — and a tap on the backdrop puts the keyboard
            // away, which is where a thumb goes to dismiss one.
            .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } }
            .onSizeChanged { size ->
                if (size.height != rootHeightPx) rootHeightPx = size.height
                if (size.height > tallestRootPx) tallestRootPx = size.height
            },
    ) {
        // If the window itself resized for the keyboard, the root has
        // already shrunk by that much and its bottom already sits above
        // the keyboard; only the un-resized remainder of the IME inset
        // still needs padding. If it did not resize, the full inset does.
        // Either way the form block ends up just above the keyboard, at
        // any density and any keyboard size, with no empty gap.
        val resizedPx = (tallestRootPx - rootHeightPx).coerceAtLeast(0)
        val effectiveImePx = (imeCurrent - resizedPx).coerceAtLeast(0)
        val bottomInsetDp = with(density) { (if (imeCurrent > 0) effectiveImePx else navBottom).toDp() }

        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState > initialState
                val slide = tween<IntOffset>(420)
                (slideInHorizontally(slide) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(320, 100)))
                    .togetherWith(
                        slideOutHorizontally(slide) { if (forward) -it / 3 else it / 3 } + fadeOut(tween(200)),
                    )
            },
            label = "onboardingPage",
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) { shown ->
            OnboardingPage {
                when (shown) {
                    PAGE_NAME -> NamePage(
                        imeFraction = imeFraction,
                        bottomInset = bottomInsetDp,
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

        // Language and FAQ, top right from the very first screen, so the
        // language can be chosen before anything else renders in it.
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
            AlertDialog(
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

/**
 * Early language picker on the welcome screen. Names are endonyms (each
 * language in itself) so the list is readable whatever is currently chosen.
 * Picking one restarts the process, which lands back on this welcome screen
 * in the chosen language.
 */
@Composable
private fun WelcomeLanguageDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.app_language)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SUPPORTED_LANGUAGES.forEach { language ->
                    val locale = Locale.forLanguageTag(language.tag)
                    val endonym = locale.getDisplayLanguage(locale)
                        .replaceFirstChar { it.titlecase(locale) }
                    Text(
                        text = endonym,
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

/** The column every page is laid out in, capped so a tablet doesn't stretch it. */
@Composable
private fun OnboardingPage(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .padding(horizontal = 28.dp),
            content = content,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.NamePage(
    imeFraction: Float,
    bottomInset: androidx.compose.ui.unit.Dp,
    name: String,
    onNameChange: (String) -> Unit,
    onSkip: () -> Unit,
    onNext: () -> Unit,
) {
    // Two anchored blocks, never one overflowing column: the heading block
    // is pinned to the top (below the status bar) and the form block is
    // pinned to the bottom, just above the keyboard. A single column with
    // a weight spacer could overflow when the keyboard rose, clipping the
    // Welcome heading away and stranding the form far above the keyboard.
    //
    // As the keyboard rises the iconic header (icon, app name, slogan) and
    // the explanatory text fold away in exact step with the IME insets, and
    // they return the same way as it falls: no delay, no jump. The Welcome
    // heading itself always stays, above the form.
    val f = imeFraction
    Box(Modifier.weight(1f).fillMaxWidth()) {
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
            Spacer(Modifier.height((48f - 32f * f).dp))
            if (f < 1f) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .collapseWithIme(f)
                        .graphicsLayer { alpha = 1f - f },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    WelcomeHeader()
                    Spacer(Modifier.height(44.dp))
                }
            }
            Text(
                text = stringResource(R.string.onboarding_welcome_heading),
                style = MaterialTheme.typography.headlineMedium,
                fontSize = 28.sp,
                fontWeight = FontWeight.W700,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            if (f < 1f) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .collapseWithIme(f)
                        .graphicsLayer { alpha = 1f - f },
                ) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.onboarding_title),
                        style = MaterialTheme.typography.bodyLarge,
                        fontSize = 17.sp,
                        lineHeight = 24.sp,
                        color = Color.White.copy(alpha = 0.82f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = bottomInset + 12.dp),
        ) {
            Text(
                text = stringResource(R.string.onboarding_name_prompt),
                style = MaterialTheme.typography.titleMedium,
                fontSize = 17.sp,
                color = Color.White.copy(alpha = 0.78f),
                modifier = Modifier.padding(start = 4.dp),
            )
            Spacer(Modifier.height(12.dp))
            NameField(value = name, onValueChange = onNameChange, onDone = onNext)
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.onboarding_name_footer),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(28.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(
                    label = stringResource(R.string.onboarding_skip),
                    onClick = onSkip,
                    primary = false,
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    label = stringResource(R.string.onboarding_next),
                    onClick = onNext,
                    enabled = name.isNotBlank(),
                    primary = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * Shrinks this block's height by the keyboard fraction, sliding its content
 * up as it folds, so it disappears and returns in step with the keyboard.
 */
private fun Modifier.collapseWithIme(fraction: Float): Modifier =
    this.clipToBounds().layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val height = (placeable.height * (1f - fraction)).roundToInt().coerceAtLeast(0)
        layout(placeable.width, height) {
            placeable.placeRelative(0, -(placeable.height * fraction).roundToInt())
        }
    }

@Composable
private fun ColumnScope.ConnectPage(
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onSkip: () -> Unit,
) {
    Spacer(Modifier.height(16.dp))
    BackButton(onBack)
    Spacer(Modifier.height(12.dp))
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        WelcomeHeader()
    }
    Spacer(Modifier.height(36.dp))
    Title(stringResource(R.string.onboarding_connect_title))
    Spacer(Modifier.height(14.dp))
    Text(
        text = stringResource(R.string.onboarding_connect_body),
        style = MaterialTheme.typography.bodyLarge,
        fontSize = 17.sp,
        lineHeight = 23.sp,
        color = Color.White.copy(alpha = 0.72f),
    )

    Spacer(Modifier.weight(1f))

    PillButton(
        label = stringResource(R.string.onboarding_sign_in_google),
        onClick = onSignIn,
        primary = true,
        leading = {
            Image(
                painter = painterResource(Res.drawable.ic_google_g),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
    )
    Spacer(Modifier.height(12.dp))
    PillButton(
        label = stringResource(R.string.onboarding_skip_sign_in),
        onClick = onSkip,
        primary = false,
    )
    Spacer(
        Modifier
            .navigationBarsPadding()
            .height(16.dp),
    )
}

/** Iconic lily icon, app name and slogan, centered at the top of both pages. */
@Composable
private fun WelcomeHeader(iconSize: androidx.compose.ui.unit.Dp = 96.dp) {
    Image(
        painter = androidPainterResource(R.drawable.ic_lilybloom_icon),
        contentDescription = null,
        modifier = Modifier
            .size(iconSize)
            .clip(RoundedCornerShape(24.dp)),
    )
    Spacer(Modifier.height(16.dp))
    Text(
        text = stringResource(R.string.welcome_app_name),
        style = MaterialTheme.typography.headlineLarge,
        fontSize = 32.sp,
        fontWeight = FontWeight.W700,
        color = Color.White,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = stringResource(R.string.welcome_slogan),
        style = MaterialTheme.typography.bodyMedium,
        fontSize = 15.sp,
        color = Color.White.copy(alpha = 0.65f),
        textAlign = TextAlign.Center,
    )
}

/** Replay's heading, scaled up: the one line each page exists to say. */
@Composable
private fun Title(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.displayLarge.copy(
            fontSize = 40.sp,
            lineHeight = 44.sp,
            letterSpacing = (-1.2).sp,
        ),
        color = Color.White,
    )
}

/**
 * The name, set in the heading's own face and weight so what you type reads
 * as part of the page rather than a form on top of it.
 */
@Composable
private fun NameField(value: String, onValueChange: (String) -> Unit, onDone: () -> Unit) {
    val style = MaterialTheme.typography.displayLarge.copy(
        fontSize = 26.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.6).sp,
        color = Color.White,
    )
    Box(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = stringResource(R.string.onboarding_name_hint),
                style = style,
                color = Color.White.copy(alpha = 0.38f),
                maxLines = 1,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = style,
            cursorBrush = SolidColor(Color.White),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(onNext = { onDone() }),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * A full-width capsule. Primary is white on the mesh, the way Apple Music's
 * own welcome sheet does it; secondary is the same shape in frosted white, so
 * the pair reads as a choice rather than a button and an afterthought.
 */
@Composable
private fun PillButton(
    label: String,
    onClick: () -> Unit,
    primary: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(stiffness = 900f), label = "pillScale")
    val alpha by animateFloatAsState(if (enabled) 1f else 0.4f, tween(180), label = "pillAlpha")
    Row(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .clip(CircleShape)
            .background(if (primary) Color.White else Color.White.copy(alpha = 0.16f))
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontSize = 17.sp,
            fontWeight = FontWeight.W700,
            color = if (primary) Color.Black else Color.White,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
private fun BackButton(onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = LilyBloomIcons.ChevronRight,
            contentDescription = stringResource(R.string.onboarding_back),
            tint = Color.White,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { scaleX = -1f },
        )
    }
}

private const val PAGE_NAME = 0
private const val PAGE_CONNECT = 1

/** Long enough for a full name; the party server keeps the first 80. */
private const val NAME_LIMIT = 40

