package com.lilybloom.music.island

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.AlertAction
import com.lilybloom.music.ui.components.AlertRule
import com.lilybloom.music.ui.components.IosAlertPopup
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.components.LiquidBubbleSlider
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.screens.RowDivider
import com.lilybloom.music.ui.screens.SegmentedControl
import com.lilybloom.music.ui.screens.SettingsGroup
import com.lilybloom.music.ui.screens.SettingsRow
import com.lilybloom.music.ui.screens.SettingsSubRow
import com.lilybloom.music.ui.screens.SliderRow
import kotlin.math.roundToInt

/** The lyric font dropdown for one island state: searchable, with system fonts. */
@Composable
internal fun LyricFontPopup(
    selected: IslandLyricFont,
    onSelect: (IslandLyricFont) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var importedFile by remember { mutableStateOf(IslandImportedFont.selectedFile(context)) }
    var importFailed by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val displayName = runCatching {
            context.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        val imported = IslandImportedFont.importFrom(context, uri, displayName)
        if (imported != null) {
            importedFile = imported
            importFailed = false
            onSelect(IslandLyricFont.IMPORTED)
        } else {
            importFailed = true
        }
    }

    val systemFonts = listOf(
        IslandLyricFont.DEFAULT, IslandLyricFont.SERIF, IslandLyricFont.MONOSPACE,
        IslandLyricFont.CONDENSED, IslandLyricFont.LIGHT, IslandLyricFont.MEDIUM,
        IslandLyricFont.BOLD, IslandLyricFont.BLACK, IslandLyricFont.CASUAL,
        IslandLyricFont.CURSIVE,
    )
    val appFonts = listOf(IslandLyricFont.SF_PRO, IslandLyricFont.CORMORANT)

    IosAlertPopup(onDismiss = onDismiss, widthFraction = 0.9f) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 19.dp),
        ) {
            Text(
                text = stringResource(R.string.dynamic_island_lyric_font),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.W600,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (query.isEmpty()) {
                            Text(
                                text = stringResource(R.string.dynamic_island_font_search),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        inner()
                    },
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                FontSection(
                    title = stringResource(R.string.dynamic_island_font_system),
                    fonts = systemFonts,
                    query = query,
                    selected = selected,
                    onSelect = onSelect,
                )
                FontSection(
                    title = stringResource(R.string.dynamic_island_font_app),
                    fonts = appFonts,
                    query = query,
                    selected = selected,
                    onSelect = onSelect,
                )
                Text(
                    text = stringResource(R.string.dynamic_island_font_imported)
                        .uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
                )
                val file = importedFile
                if (file != null) {
                    FontRow(
                        label = file.name,
                        font = IslandLyricFont.IMPORTED,
                        selected = selected == IslandLyricFont.IMPORTED,
                        onClick = { onSelect(IslandLyricFont.IMPORTED) },
                    )
                } else {
                    Text(
                        text = stringResource(R.string.dynamic_island_font_none_imported),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (importFailed) {
                    Text(
                        text = stringResource(R.string.dynamic_island_font_import_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
        AlertRule()
        AlertAction(
            label = stringResource(R.string.dynamic_island_font_import),
            emphasised = true,
            onClick = {
                importLauncher.launch(
                    arrayOf(
                        "font/ttf", "font/otf", "application/x-font-ttf",
                        "application/x-font-otf", "application/octet-stream",
                    ),
                )
            },
        )
        if (importedFile != null) {
            AlertRule()
            AlertAction(
                label = stringResource(R.string.delete),
                emphasised = false,
                destructive = true,
                onClick = {
                    IslandImportedFont.clear(context)
                    importedFile = null
                    if (selected == IslandLyricFont.IMPORTED) {
                        onSelect(IslandLyricFont.DEFAULT)
                    }
                },
            )
        }
        AlertRule()
        AlertAction(
            label = stringResource(R.string.cancel),
            emphasised = false,
            onClick = onDismiss,
        )
    }
}

@Composable
private fun FontSection(
    title: String,
    fonts: List<IslandLyricFont>,
    query: String,
    selected: IslandLyricFont,
    onSelect: (IslandLyricFont) -> Unit,
) {
    val visible = fonts.filter { font ->
        query.isBlank() ||
            font.name.replace('_', ' ').contains(query, ignoreCase = true)
    }
    if (visible.isEmpty()) return
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
    )
    visible.forEach { font ->
        FontRow(
            label = stringResource(font.labelRes()),
            font = font,
            selected = font == selected,
            onClick = { onSelect(font) },
        )
    }
}

/** One font choice, previewing the sample lyric in its own face. */
@Composable
private fun FontRow(
    label: String,
    font: IslandLyricFont,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(
                if (selected) {
                    Modifier.background(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                    )
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.dynamic_island_preview_lyric),
                fontFamily = previewFontFamily(font),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Icon(
                SfIcons.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** The Compose face matching an island lyric font, for previews. */
@Composable
internal fun previewFontFamily(font: IslandLyricFont): FontFamily {
    val context = LocalContext.current
    val importedFamily = remember(context, font) {
        if (font == IslandLyricFont.IMPORTED) {
            IslandImportedFont.selectedFile(context)?.let { file ->
                runCatching { FontFamily(Font(file)) }.getOrNull()
            }
        } else {
            null
        }
    }
    return when (font) {
        IslandLyricFont.SERIF -> FontFamily.Serif
        IslandLyricFont.CORMORANT ->
            FontFamily(Font(R.font.cormorant_garamond_bold, FontWeight.W700))
        IslandLyricFont.MONOSPACE -> FontFamily.Monospace
        IslandLyricFont.SF_PRO ->
            FontFamily(Font(R.font.sf_pro_display_bold, FontWeight.W700))
        IslandLyricFont.IMPORTED -> importedFamily ?: FontFamily.Default
        else -> FontFamily.Default
    }
}
