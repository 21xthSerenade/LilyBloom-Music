package com.lilybloom.music.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Precision
import com.lilybloom.music.AppLocale
import com.lilybloom.music.R
import com.lilybloom.music.data.model.CARD_ART_PX
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.iosMenuColors
import com.lilybloom.music.ui.components.iosMenuPanel
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.theme.LilyBloomTheme
import com.lilybloom.music.ui.theme.SystemBarIcons

/**
 * The setup screen the launcher shows when a widget is placed, and again
 * when a placed widget is reconfigured where the host supports it
 * (`widgetFeatures="reconfigurable"` in the provider XML).
 *
 * One screen for every widget type and size: the choices are the same
 * shape — style, glass tint, size variant where the widget has sizes,
 * the lyric line, and which of Like / Shuffle / Ambient sit beside the
 * transport — and they are saved per widget id ([MediaWidgetConfig]),
 * so two instances of the same widget can look different.
 *
 * The preview is sticky under the title while the choices scroll
 * beneath it, and it follows every choice live with the track that is
 * actually playing, or the placeholder when nothing has. Choices are
 * the app's own material, not the system's: liquid-glass cards, the
 * iOS menu panel as the dropdown popup, the iOS switch, and a white
 * neutral accent — never the theme's purple or teal, which read as
 * another app's screen next to the widget it was setting up.
 *
 * The result contract is the platform's: [Activity.RESULT_CANCELED] is
 * set before anything is drawn, so backing out of a fresh placement
 * removes the widget and backing out of a reconfigure keeps the old
 * choices. Done saves, redraws every widget (this instance included —
 * with a configure activity the host does not call `onUpdate` on
 * placement, so this redraw is the first draw), and answers
 * [Activity.RESULT_OK] with the widget id.
 */
class MediaWidgetConfigActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val widgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val provider = runCatching {
            AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId)?.provider?.className
        }.getOrNull().orEmpty()
        val pill = provider.endsWith("MediaWidgetPill")
        val label = when {
            pill -> R.string.widget_pill_label
            provider.endsWith("MediaWidgetSquare") -> R.string.widget_square_label
            provider.endsWith("MediaWidgetLarge") -> R.string.widget_large_label
            else -> R.string.widget_wide_label
        }
        val initial = MediaWidgetConfig.load(this, widgetId, pill)
        val snapshot = MediaWidgetSnapshot.load(this)
        setContent {
            val dark = isSystemInDarkTheme()
            LilyBloomTheme(darkTheme = dark) {
                SystemBarIcons(dark = !dark)
                CompositionLocalProvider(LocalLiquidGlassEnabled provides true) {
                    WidgetConfigScreen(
                        labelRes = label,
                        pill = pill,
                        initial = initial,
                        snapshot = snapshot,
                        onCancel = { finish() },
                        onDone = { config ->
                            MediaWidgetConfig.save(this, widgetId, config)
                            // With a configure activity the host skips
                            // onUpdate at placement, so this refresh is
                            // the widget's first draw as well as the
                            // reconfigure redraw.
                            MediaWidget.refresh(this)
                            setResult(
                                RESULT_OK,
                                Intent().putExtra(
                                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                                    widgetId,
                                ),
                            )
                            finish()
                        },
                    )
                }
            }
        }
    }
}

/** The screen's neutral palette: white accent on dark, ink on light. */
private class ConfigPalette(val dark: Boolean) {
    val page: Color = if (dark) Color.Black else Color(0xFFF2F2F7)
    val pageGlow: Color = if (dark) Color(0xFF1A1C22) else Color(0xFFFFFFFF)
    val ink: Color = if (dark) Color.White else Color(0xFF111318)
    val inkSoft: Color =
        if (dark) Color.White.copy(alpha = 0.60f) else Color(0xFF111318).copy(alpha = 0.55f)
    val cardFallback: Color =
        if (dark) Color(0xFF1C1C1E) else Color.White.copy(alpha = 0.82f)
    val hairline: Color =
        if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)

    /** The one accent: a white pill on dark, near-black on light. */
    val accent: Color = if (dark) Color.White else Color(0xFF111318)
    val onAccent: Color = if (dark) Color.Black else Color.White
}

@Composable
private fun WidgetConfigScreen(
    labelRes: Int,
    pill: Boolean,
    initial: MediaWidgetConfig,
    snapshot: MediaWidgetSnapshot,
    onCancel: () -> Unit,
    onDone: (MediaWidgetConfig) -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val palette = remember(dark) { ConfigPalette(dark) }
    var config by remember { mutableStateOf(initial) }
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(palette.pageGlow, palette.page)),
            )
            .statusBarsPadding(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(18.dp))
            Entrance(appeared, 0) {
                Text(
                    text = stringResource(R.string.appearance),
                    color = palette.ink,
                    fontSize = 28.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Entrance(appeared, 1) {
                Text(
                    text = stringResource(labelRes),
                    color = palette.inkSoft,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(top = 3.dp, bottom = 16.dp),
                )
            }
            // Sticky: the preview stays while the choices scroll.
            Entrance(appeared, 2) {
                WidgetPreview(config = config, snapshot = snapshot, pill = pill, palette = palette)
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(22.dp))
            Entrance(appeared, 3) {
                GlassCard(palette) {
                    DropdownRow(
                        palette = palette,
                        title = stringResource(R.string.widget_config_style),
                        options = listOf(
                            WidgetStyle.AUTO to R.string.system,
                            WidgetStyle.VINYL to R.string.vinyl_artwork,
                            WidgetStyle.ARTWORK to R.string.widget_style_artwork_full,
                            WidgetStyle.LIQUID_GLASS to R.string.liquid_glass,
                            WidgetStyle.MINIMAL to R.string.widget_config_minimal,
                            WidgetStyle.POSTER to R.string.widget_style_poster,
                            WidgetStyle.AMBIENT to R.string.widget_style_ambient,
                        ),
                        selected = config.style,
                        onSelect = { config = config.copy(style = it) },
                    )
                    CardDivider(palette)
                    DropdownRow(
                        palette = palette,
                        title = stringResource(R.string.liquid_glass),
                        options = listOf(
                            WidgetGlass.AUTO to R.string.system,
                            WidgetGlass.DARK to R.string.dark,
                            WidgetGlass.LIGHT to R.string.light,
                            // "Bening" in Indonesian: the clear glass,
                            // not the verb "clear" the old string said.
                            WidgetGlass.CLEAR to R.string.widget_glass_clear,
                        ),
                        selected = config.glass,
                        onSelect = { config = config.copy(glass = it) },
                    )
                    if (!pill) {
                        CardDivider(palette)
                        DropdownRow(
                            palette = palette,
                            title = stringResource(R.string.widget_config_size),
                            options = listOf(
                                WidgetVariant.AUTO to R.string.system,
                                WidgetVariant.COMPACT to R.string.widget_config_compact,
                                WidgetVariant.WIDE to R.string.widget_config_wide,
                                WidgetVariant.LARGE to R.string.widget_config_large,
                            ),
                            selected = config.variant,
                            onSelect = { config = config.copy(variant = it) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            Entrance(appeared, 4) {
                Column {
                    SectionHeader(stringResource(R.string.buttons), palette)
                    GlassCard(palette) {
                        ToggleRow(
                            palette,
                            stringResource(R.string.synced_lyrics),
                            config.showLyrics,
                        ) { config = config.copy(showLyrics = it) }
                        CardDivider(palette)
                        ToggleRow(
                            palette,
                            stringResource(R.string.like),
                            config.showLike,
                        ) { config = config.copy(showLike = it) }
                        CardDivider(palette)
                        ToggleRow(
                            palette,
                            stringResource(R.string.shuffle),
                            config.showShuffle,
                        ) { config = config.copy(showShuffle = it) }
                        CardDivider(palette)
                        ToggleRow(
                            palette,
                            stringResource(R.string.ambient_display),
                            config.showAmbient,
                        ) { config = config.copy(showAmbient = it) }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }

        // The verdict bar, pinned under the scroll.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillButton(
                text = stringResource(R.string.cancel),
                fill = if (dark) Color.White.copy(alpha = 0.10f)
                else Color.Black.copy(alpha = 0.06f),
                textColor = palette.ink,
                modifier = Modifier.weight(1f),
                onClick = onCancel,
            )
            PillButton(
                text = stringResource(R.string.done),
                fill = palette.accent,
                textColor = palette.onAccent,
                modifier = Modifier.weight(1f),
                onClick = { onDone(config) },
            )
        }
    }
}

/** One staggered rise-and-fade as the screen arrives. */
@Composable
private fun Entrance(appeared: Boolean, step: Int, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = appeared,
        enter = fadeIn(tween(420, delayMillis = step * 55)) +
            slideInVertically(tween(420, delayMillis = step * 55)) { it / 5 },
    ) {
        content()
    }
}

@Composable
private fun SectionHeader(text: String, palette: ConfigPalette) {
    Text(
        text = text.uppercase(java.util.Locale.ROOT),
        color = palette.inkSoft,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
    )
}

@Composable
private fun GlassCard(palette: ConfigPalette, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 18.dp,
                shape = RoundedCornerShape(26.dp),
                ambientColor = Color.Black.copy(alpha = 0.18f),
                spotColor = Color.Black.copy(alpha = 0.18f),
            )
            .lightweightLiquidGlass(
                shape = RoundedCornerShape(26.dp),
                fallbackColor = palette.cardFallback,
            )
            .padding(vertical = 4.dp),
    ) {
        content()
    }
}

@Composable
private fun CardDivider(palette: ConfigPalette) {
    HorizontalDivider(
        modifier = Modifier.padding(start = 18.dp),
        thickness = 0.5.dp,
        color = palette.hairline,
    )
}

@Composable
private fun ToggleRow(
    palette: ConfigPalette,
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onChange(!checked) }
            .heightIn(min = 54.dp)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = palette.ink,
            fontSize = 16.sp,
            modifier = Modifier.weight(1f),
        )
        IosSwitch(checked = checked, onCheckedChange = onChange)
    }
}

/**
 * A settings row whose value opens the app's dropdown popup: the iOS
 * menu panel hung under the row's trailing edge, growing out of its
 * top corner, the current choice checked in neutral ink. Not the
 * system menu, and not a row of chips.
 */
@Composable
private fun <T> DropdownRow(
    palette: ConfigPalette,
    title: String,
    options: List<Pair<T, Int>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
        label = "dropdownChevron",
    )
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { expanded = !expanded }
                .heightIn(min = 54.dp)
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = palette.ink,
                fontSize = 16.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(
                    options.firstOrNull { it.first == selected }?.second
                        ?: R.string.system,
                ),
                color = palette.inkSoft,
                fontSize = 16.sp,
                maxLines = 1,
            )
            Spacer(Modifier.width(5.dp))
            Icon(
                imageVector = SfIcons.ChevronRight,
                contentDescription = null,
                tint = palette.inkSoft,
                modifier = Modifier
                    .size(15.dp)
                    .rotate(chevron),
            )
        }
        if (expanded) {
            val density = LocalDensity.current
            val colors = iosMenuColors()
            val transition = remember { MutableTransitionState(false) }
            transition.targetState = true
            Popup(
                alignment = Alignment.TopEnd,
                offset = IntOffset(0, with(density) { 56.dp.roundToPx() }),
                onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = true),
            ) {
                AnimatedVisibility(
                    visibleState = transition,
                    enter = fadeIn(tween(180)) + scaleIn(
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f),
                        initialScale = 0.86f,
                        transformOrigin = TransformOrigin(0.92f, 0f),
                    ),
                    exit = fadeOut(tween(120)),
                ) {
                    Column(
                        modifier = Modifier
                            .width(248.dp)
                            .iosMenuPanel(colors = colors)
                            .padding(vertical = 6.dp),
                    ) {
                        options.forEachIndexed { index, (value, labelRes) ->
                            if (index > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 46.dp, end = 16.dp),
                                    thickness = 0.5.dp,
                                    color = colors.separator,
                                )
                            }
                            val isSelected = value == selected
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(
                                        interactionSource = remember {
                                            MutableInteractionSource()
                                        },
                                        indication = null,
                                    ) {
                                        onSelect(value)
                                        expanded = false
                                    }
                                    .heightIn(min = 46.dp)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier.width(26.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = SfIcons.Check,
                                            contentDescription = null,
                                            tint = colors.label,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = stringResource(labelRes),
                                    color = colors.label,
                                    fontSize = 16.sp,
                                    fontWeight = if (isSelected) {
                                        FontWeight.SemiBold
                                    } else {
                                        FontWeight.Normal
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PillButton(
    text: String,
    fill: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 600f),
        label = "pillPress",
    )
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .shadow(
                elevation = 10.dp,
                shape = RoundedCornerShape(50),
                ambientColor = Color.Black.copy(alpha = 0.16f),
                spotColor = Color.Black.copy(alpha = 0.16f),
            )
            .clip(RoundedCornerShape(50))
            .background(fill)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

// ---- preview ----

/**
 * The widget as it will sit on the home screen, following the choices
 * live: artwork full-bleed (or the vinyl disc, or bare), the glass
 * band carrying title, lyric and transport, its height breathing
 * between the size variants. The band is real glass over the sleeve —
 * translucent fill, a lit top edge, a hairline rim — and the clear
 * tint takes the sheet away entirely.
 */
@Composable
private fun WidgetPreview(
    config: MediaWidgetConfig,
    snapshot: MediaWidgetSnapshot,
    pill: Boolean,
    palette: ConfigPalette,
) {
    val height by animateDpAsState(
        targetValue = when {
            pill -> 104.dp
            config.variant == WidgetVariant.COMPACT -> 132.dp
            config.variant == WidgetVariant.LARGE -> 228.dp
            else -> 186.dp
        },
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 320f),
        label = "previewHeight",
    )
    val effectiveDark = when {
        config.style == WidgetStyle.POSTER || config.style == WidgetStyle.AMBIENT ||
            config.style == WidgetStyle.VINYL -> true
        config.glass == WidgetGlass.DARK -> true
        config.glass == WidgetGlass.LIGHT -> false
        else -> palette.dark
    }
    val previewInk = if (effectiveDark) Color.White else Color(0xFF111318)
    val bandFill by animateColorAsState(
        targetValue = when {
            config.style == WidgetStyle.POSTER || config.style == WidgetStyle.AMBIENT ||
                config.style == WidgetStyle.ARTWORK || config.style == WidgetStyle.MINIMAL ->
                Color.Transparent
            config.style == WidgetStyle.LIQUID_GLASS ->
                if (effectiveDark) Color.White.copy(alpha = 0.20f)
                else Color.White.copy(alpha = 0.55f)
            config.glass == WidgetGlass.CLEAR -> Color.Transparent
            else -> if (effectiveDark) {
                Color.Black.copy(alpha = 0.38f)
            } else {
                Color.White.copy(alpha = 0.42f)
            }
        },
        animationSpec = tween(320),
        label = "previewBand",
    )
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .shadow(
                elevation = 24.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.28f),
                spotColor = Color.Black.copy(alpha = 0.28f),
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    if (palette.dark) {
                        listOf(Color(0xFF262A35), Color(0xFF14161D))
                    } else {
                        listOf(Color(0xFFDDE3EF), Color(0xFFB9C2D6))
                    },
                ),
            )
            .border(0.5.dp, Color.White.copy(alpha = 0.22f), shape),
    ) {
        val artwork = snapshot.artworkUrl
        if (config.style != WidgetStyle.MINIMAL && !artwork.isNullOrBlank()) {
            val context = androidx.compose.ui.platform.LocalContext.current
            val request = remember(artwork) {
                ImageRequest.Builder(context)
                    .data(artwork.artworkAt(CARD_ART_PX) ?: artwork)
                    .size(CARD_ART_PX)
                    .precision(Precision.EXACT)
                    .allowHardware(true)
                    .build()
            }
            if (config.style == WidgetStyle.VINYL) {
                // The sleeve as a disc over its own dimmed artwork.
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 0.45f },
                )
                // The same disc the widget draws: glossy black outer
                // band (the outer 30% of the radius), artwork ring out
                // to 70%, black centre hub at 10%. While music plays it
                // turns from the playhead's angle; the animated value is
                // read inside graphicsLayer, so only the layer redraws,
                // never the preview around it. Paused, it rests at the
                // playhead's angle.
                val discTransition = rememberInfiniteTransition(label = "vinylPreview")
                val discTurn by discTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(MediaWidgetSnapshot.VINYL_TURN_MS.toInt()),
                        repeatMode = RepeatMode.Restart,
                    ),
                    label = "vinylPreviewTurn",
                )
                val discBase = snapshot.vinylAngleDegrees(
                    android.os.SystemClock.elapsedRealtime(),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 16.dp)
                        .size(92.dp)
                        .graphicsLayer {
                            rotationZ = discBase +
                                if (snapshot.isPlaying) discTurn else 0f
                        }
                        .shadow(14.dp, CircleShape)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0xFF3A3A42),
                                    Color(0xFF0B0B0E),
                                    Color(0xFF26262E),
                                ),
                            ),
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = request,
                        contentDescription = stringResource(R.string.widget_artwork),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(64.4.dp)
                            .clip(CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape),
                    )
                    Box(
                        modifier = Modifier
                            .size(9.2.dp)
                            .clip(CircleShape)
                            .background(Color.Black)
                            .border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape),
                    )
                }
            } else {
                AsyncImage(
                    model = request,
                    contentDescription = stringResource(R.string.widget_artwork),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = when (config.style) {
                                WidgetStyle.AMBIENT -> 0.26f
                                WidgetStyle.LIQUID_GLASS -> 0.55f
                                else -> 1f
                            }
                        },
                )
                // Style washes, matching the widget composite: poster
                // vignette, ambient black sink, liquid-glass frost.
                val wash = when (config.style) {
                    WidgetStyle.POSTER -> Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
                    )
                    WidgetStyle.AMBIENT -> Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.92f)),
                    )
                    WidgetStyle.LIQUID_GLASS -> Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.28f),
                            Color.White.copy(alpha = 0.10f),
                        ),
                    )
                    WidgetStyle.ARTWORK -> Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.28f)),
                    )
                    else -> Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Transparent),
                    )
                }
                Box(Modifier.fillMaxSize().background(wash))
            }
        }
        // The glass band.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(bandFill)
                .then(
                    if (config.glass == WidgetGlass.CLEAR ||
                        config.style == WidgetStyle.POSTER ||
                        config.style == WidgetStyle.AMBIENT ||
                        config.style == WidgetStyle.ARTWORK ||
                        config.style == WidgetStyle.MINIMAL
                    ) {
                        Modifier
                    } else {
                        Modifier.border(
                            width = 0.5.dp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.38f),
                                    Color.White.copy(alpha = 0.05f),
                                ),
                            ),
                            shape = RoundedCornerShape(0.dp),
                        )
                    },
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = if (config.style == WidgetStyle.POSTER) {
                Alignment.Start
            } else {
                Alignment.CenterHorizontally
            },
        ) {
            Text(
                text = if (snapshot.hasTrack) {
                    snapshot.title
                } else {
                    stringResource(R.string.widget_preview_title)
                },
                color = previewInk,
                fontSize = when (config.style) {
                    WidgetStyle.POSTER -> 21.sp
                    WidgetStyle.AMBIENT, WidgetStyle.MINIMAL -> 15.sp
                    else -> 16.sp
                },
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            AnimatedVisibility(
                visible = config.showLyrics && config.style != WidgetStyle.POSTER,
            ) {
                Text(
                    text = snapshot.lyricLine.takeIf { it.isNotBlank() }
                        ?.let { "♪ $it" }
                        ?: stringResource(R.string.widget_preview_artist),
                    color = previewInk.copy(alpha = 0.78f),
                    fontSize = if (config.style == WidgetStyle.AMBIENT) 15.sp else 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
            Row(
                modifier = Modifier.padding(top = 5.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val bare = config.style == WidgetStyle.POSTER ||
                    config.style == WidgetStyle.AMBIENT
                if (config.showLike && !bare) PreviewIcon(R.drawable.ic_widget_star, previewInk)
                PreviewIcon(R.drawable.ic_widget_previous, previewInk)
                PreviewIcon(
                    MediaWidgetSnapshot.toggleIconRes(snapshot.isPlaying),
                    previewInk,
                    large = true,
                )
                PreviewIcon(R.drawable.ic_widget_next, previewInk)
                if (config.showShuffle && !bare) PreviewIcon(R.drawable.ic_widget_shuffle, previewInk)
                if (config.showAmbient && !bare) PreviewIcon(R.drawable.ic_widget_ambient, previewInk)
            }
        }
    }
}

@Composable
private fun PreviewIcon(res: Int, tint: Color, large: Boolean = false) {
    Image(
        painter = painterResource(res),
        contentDescription = null,
        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(tint),
        modifier = Modifier
            .size(if (large) 46.dp else 38.dp)
            .padding(if (large) 8.dp else 9.dp),
    )
}
