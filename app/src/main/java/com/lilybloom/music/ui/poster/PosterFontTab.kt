package com.lilybloom.music.ui.poster

import android.widget.Toast
import android.graphics.Typeface
import android.widget.TextView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.IosAlertPopup
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.ui.components.liquidGlassRim
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The label for a built-in face; imported faces carry their file name. */
internal fun posterFontLabelRes(font: PosterFont): Int = when (font) {
    PosterFont.APP -> R.string.poster_font_app
    PosterFont.SERIF -> R.string.poster_font_serif
    PosterFont.SYSTEM_SANS -> R.string.poster_font_system_sans
    PosterFont.SYSTEM_LIGHT -> R.string.poster_font_system_light
    PosterFont.SYSTEM_MEDIUM -> R.string.poster_font_system_medium
    PosterFont.SYSTEM_BLACK -> R.string.poster_font_system_black
    PosterFont.SYSTEM_SERIF -> R.string.poster_font_system_serif
    PosterFont.MONO -> R.string.poster_font_mono
    PosterFont.CONDENSED -> R.string.poster_font_condensed
    PosterFont.CURSIVE -> R.string.poster_font_cursive
    PosterFont.CASUAL -> R.string.poster_font_casual
    PosterFont.IMPORTED -> R.string.poster_font_imported
}

/** Built-in faces in picker order: the app's own, then the system's. */
internal val POSTER_BUILTIN_FONTS = listOf(
    PosterFont.APP,
    PosterFont.SERIF,
    PosterFont.SYSTEM_SANS,
    PosterFont.SYSTEM_LIGHT,
    PosterFont.SYSTEM_MEDIUM,
    PosterFont.SYSTEM_BLACK,
    PosterFont.SYSTEM_SERIF,
    PosterFont.MONO,
    PosterFont.CONDENSED,
    PosterFont.CURSIVE,
    PosterFont.CASUAL,
)

/** The card font choice: a row naming the current face, opening the font popup. */
@Composable
internal fun PosterFontRow(
    font: PosterFont,
    importedFontPath: String?,
    sample: String,
    onFontChange: (PosterFont, String?) -> Unit,
    onImportedFontDeleted: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var importedFiles by remember { mutableStateOf(importedFontFiles(context)) }
    var importing by remember { mutableStateOf(false) }

    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            val imported = importPosterFont(context, uri)
            importing = false
            if (imported == null) {
                Toast.makeText(
                    context, R.string.poster_font_import_failed, Toast.LENGTH_LONG,
                ).show()
            } else {
                importedFiles = importedFontFiles(context)
                onFontChange(PosterFont.IMPORTED, imported.absolutePath)
            }
        }
    }

    val importedHeld = importedFontPath?.let { File(it) }?.takeIf { it.isFile }
    val currentLabel = if (font == PosterFont.IMPORTED && importedHeld != null) {
        importedHeld.nameWithoutExtension
    } else {
        stringResource(posterFontLabelRes(font))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .lightweightLiquidGlass(
                shape = RoundedCornerShape(16.dp),
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                glassAlpha = 0.42f,
            )
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(16.dp),
            )
            .clickable {
                importedFiles = importedFontFiles(context)
                query = ""
                open = true
            }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            Icons.Rounded.TextFields,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.poster_font),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                currentLabel,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.Rounded.KeyboardArrowDown,
            contentDescription = stringResource(R.string.poster_font),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }

    if (open) {
        IosAlertPopup(onDismiss = { open = false }, widthFraction = 0.9f) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    stringResource(R.string.poster_font),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(stringResource(R.string.poster_font_search_hint))
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null)
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val needle = query.trim()
                val builtins = POSTER_BUILTIN_FONTS.filter { option ->
                    needle.isBlank() ||
                        context.getString(posterFontLabelRes(option))
                            .contains(needle, ignoreCase = true)
                }
                val imported = importedFiles.filter { file ->
                    needle.isBlank() || file.name.contains(needle, ignoreCase = true)
                }
                Column(
                    modifier = Modifier
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    builtins.forEach { option ->
                        FontChoiceRow(
                            label = stringResource(posterFontLabelRes(option)),
                            sample = sample,
                            typeface = posterTypeface(context, option, null, bold = true),
                            selected = font == option,
                            onPick = {
                                onFontChange(option, null)
                                open = false
                            },
                            onDelete = null,
                        )
                    }
                    imported.forEach { file ->
                        FontChoiceRow(
                            label = file.nameWithoutExtension,
                            sample = sample,
                            typeface = posterTypeface(
                                context, PosterFont.IMPORTED, file.absolutePath,
                                bold = true,
                            ),
                            selected = font == PosterFont.IMPORTED &&
                                importedFontPath == file.absolutePath,
                            onPick = {
                                onFontChange(PosterFont.IMPORTED, file.absolutePath)
                                open = false
                            },
                            onDelete = {
                                val path = file.absolutePath
                                scope.launch(Dispatchers.IO) { file.delete() }
                                importedFiles = importedFiles.filterNot {
                                    it.absolutePath == path
                                }
                                onImportedFontDeleted(path)
                            },
                        )
                    }
                    if (builtins.isEmpty() && imported.isEmpty()) {
                        Text(
                            stringResource(R.string.poster_font_no_results),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionChip(
                        icon = Icons.Rounded.Download,
                        label = stringResource(
                            if (importing) {
                                R.string.poster_font_importing
                            } else {
                                R.string.poster_font_import
                            },
                        ),
                        modifier = Modifier.weight(1f),
                        enabled = !importing,
                    ) {
                        importPicker.launch(arrayOf("*/*"))
                    }
                    ActionChip(
                        icon = Icons.Rounded.RestartAlt,
                        label = stringResource(R.string.poster_font_reset),
                        modifier = Modifier.weight(1f),
                    ) {
                        onFontChange(PosterFont.APP, null)
                        open = false
                    }
                }
            }
        }
    }
}

/** One face in the font popup: the sample line set in the face itself. */
@Composable
internal fun FontChoiceRow(
    label: String,
    sample: String,
    typeface: Typeface?,
    selected: Boolean,
    onPick: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val fallbackSample = stringResource(R.string.poster_font_preview)
    val sampleText = sample.ifBlank { fallbackSample }
    val ink = if (selected) {
        PosterSelectedForeground
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val inkArgb = ink.toArgb()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) {
                    PosterSelectedBackground
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                },
            )
            .liquidGlassRim(RoundedCornerShape(14.dp))
            .clickable(onClick = onPick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            AndroidView(
                factory = { ctx ->
                    TextView(ctx).apply {
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        textSize = 19f
                        includeFontPadding = false
                    }
                },
                update = { view ->
                    view.text = sampleText
                    view.setTextColor(inkArgb)
                    view.typeface = typeface ?: Typeface.DEFAULT_BOLD
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) {
                    PosterSelectedForeground.copy(alpha = 0.62f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = PosterSelectedForeground,
                modifier = Modifier.size(20.dp),
            )
        }
        if (onDelete != null) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.poster_font_delete),
                    tint = if (selected) {
                        PosterSelectedForeground.copy(alpha = 0.62f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
