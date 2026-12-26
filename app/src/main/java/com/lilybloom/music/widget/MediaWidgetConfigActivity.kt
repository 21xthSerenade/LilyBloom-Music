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
import androidx.compose.animation.core.animateFloatAsState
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


/** The setup screen the launcher shows when a widget is placed. */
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
internal class ConfigPalette(val dark: Boolean) {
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
    val context = androidx.compose.ui.platform.LocalContext.current
    var liveSnapshot by remember { mutableStateOf(snapshot) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(1_000L)
            liveSnapshot = MediaWidgetSnapshot.load(context)
        }
    }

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
            Entrance(appeared, 2) {
                WidgetPreview(config = config, snapshot = liveSnapshot, pill = pill, palette = palette)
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
