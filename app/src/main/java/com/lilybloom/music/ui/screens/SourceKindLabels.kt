package com.lilybloom.music.ui.screens

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.lilybloom.music.R
import com.lilybloom.music.data.sources.SourceConfig
import com.lilybloom.music.data.sources.SourceKind

@Composable
internal fun SourceKind.localizedLabel(): String = stringResource(
    when (this) {
        SourceKind.ADDON -> R.string.source_kind_addon
        SourceKind.CUSTOM_MODULE -> R.string.source_kind_custom_module
        SourceKind.MODULE -> R.string.source_kind_module
        SourceKind.JIOSAAVN -> R.string.jiosaavn
        SourceKind.YOUTUBE -> R.string.youtube_music
    },
)

internal fun SourceKind.localizedLabel(context: Context): String = context.getString(
    when (this) {
        SourceKind.ADDON -> R.string.source_kind_addon
        SourceKind.CUSTOM_MODULE -> R.string.source_kind_custom_module
        SourceKind.MODULE -> R.string.source_kind_module
        SourceKind.JIOSAAVN -> R.string.jiosaavn
        SourceKind.YOUTUBE -> R.string.youtube_music
    },
)

@Composable
internal fun SourceConfig.localizedDisplayName(): String =
    label.ifBlank {
        baseUrl.takeIf { it.isNotBlank() }
            ?.let { runCatching { Uri.parse(it).host }.getOrNull() }
            ?: kind.localizedLabel()
    }

internal fun SourceConfig.localizedDisplayName(context: Context): String =
    label.ifBlank {
        baseUrl.takeIf { it.isNotBlank() }
            ?.let { runCatching { Uri.parse(it).host }.getOrNull() }
            ?: kind.localizedLabel(context)
    }

@Composable
internal fun SourceKind.localizedLabels(): List<String> = when (this) {
    SourceKind.ADDON -> listOf("FLAC", stringResource(R.string.lossless), "Hi-Res")
    SourceKind.CUSTOM_MODULE, SourceKind.MODULE -> listOf(
        "FLAC",
        stringResource(R.string.lossless),
        "Hi-Res",
        stringResource(R.string.source_label_plugins),
    )
    SourceKind.JIOSAAVN -> listOf(stringResource(R.string.high_quality), "320kbps")
    SourceKind.YOUTUBE -> listOf(
        stringResource(R.string.source_label_lossy),
        stringResource(R.string.source_label_full_catalogue),
        stringResource(R.string.radio),
    )
}
