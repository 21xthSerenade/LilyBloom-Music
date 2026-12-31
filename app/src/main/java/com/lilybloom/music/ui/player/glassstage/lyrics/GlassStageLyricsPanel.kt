package com.lilybloom.music.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.sharedui.resources.Res as SharedRes
import com.lilybloom.music.sharedui.resources.lyrics_not_available
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.model.Song
import android.widget.Toast
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import com.lilybloom.music.ui.player.LyricMotionStylePickerSurface

/** Glass Stage's own artwork cache namespace; never the player's key. */

@Composable
internal fun GlassStagePanel(
    queue: List<Song>,
    queueIndex: Int,
    lyrics: List<LyricLine>?,
    lyricSubLines: List<LyricLine>?,
    position: State<ReadOnlyPlaybackPosition>,
    durationMs: Long,
    isPlaying: Boolean,
    lyricsChecked: Boolean,
    onJumpTo: (Int) -> Unit,
    onSeekFraction: (Float) -> Unit,
    style: GlassStageStyle,
    tab: GlassStagePanelTab,
    onTab: (GlassStagePanelTab) -> Unit,
    lyricSubMode: String?,
    lyricSubLoading: Boolean,
    onToggleLyricSub: (String) -> Unit,
    onSettings: () -> Unit,
    onExit: () -> Unit,
    onMinimize: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val ink = glassStageInk(style)
    val pillOffset = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 44.dp else (-44).dp
    val context = LocalContext.current
    val noLyricsNotice = org.jetbrains.compose.resources.stringResource(
        SharedRes.string.lyrics_not_available,
    )
    // No lyrics (or no document identity behind them): say so, never a
    // silent dead tap.
    val toggleSub: (String) -> Unit = { mode ->
        if (lyrics.isNullOrEmpty()) {
            Toast.makeText(context, noLyricsNotice, Toast.LENGTH_SHORT).show()
        } else {
            onToggleLyricSub(mode)
        }
    }
    BoxWithConstraints(
        modifier
            .glassStageSurface(style, RoundedCornerShape(28.dp))
            .padding(top = 8.dp, start = 10.dp, end = 10.dp, bottom = 8.dp),
    ) {
        val segmentWidth = ((maxWidth - 132.dp) / 2).coerceIn(48.dp, 108.dp)
        val buttonSize = if (maxWidth < 210.dp) 34.dp else 40.dp
        // 48 dp touch around the same disc when the panel is wide enough.
        val buttonTouch = if (maxWidth >= 240.dp) 48.dp else buttonSize
        val buttonIcon = if (maxWidth < 210.dp) 18.dp else 20.dp
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(46.dp)) {
            Row(
                Modifier.align(Alignment.TopCenter).offset(x = pillOffset)
                    .glassStageSurface(style, RoundedCornerShape(50), nested = true).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassStageSegment(
                    stringResource(R.string.glass_stage_lyrics),
                    tab == GlassStagePanelTab.Lyrics, ink, Modifier.width(segmentWidth),
                ) { onTab(GlassStagePanelTab.Lyrics) }
                Box(
                    Modifier.width(1.dp).height(18.dp)
                        .background(ink.copy(alpha = 0.25f)),
                )
                GlassStageSegment(
                    stringResource(R.string.glass_stage_queue),
                    tab == GlassStagePanelTab.UpNext, ink, Modifier.width(segmentWidth),
                ) { onTab(GlassStagePanelTab.UpNext) }
            }
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = (-44).dp, y = (-2).dp).size(42.dp).clip(RoundedCornerShape(50))
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .clickable { onMinimize() },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.glassStageSurface(style, RoundedCornerShape(50), nested = true)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Icon(
                        Icons.Rounded.Remove,
                        null,
                        tint = ink,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Box(
                Modifier.align(Alignment.TopEnd).size(42.dp).offset(y = (-2).dp).clip(RoundedCornerShape(50))
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .clickable { onExit() },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.glassStageSurface(style, RoundedCornerShape(50), nested = true)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ExitToApp,
                        stringResource(R.string.glass_stage_exit),
                        tint = ink,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        AnimatedContent(
            targetState = tab,
            modifier = Modifier.fillMaxWidth().weight(1f),
            transitionSpec = {
                val direction = if (targetState == GlassStagePanelTab.UpNext) 1 else -1
                (slideInHorizontally(tween(300)) { direction * it / 3 } + fadeIn(tween(300)))
                    .togetherWith(
                        slideOutHorizontally(tween(300)) { -direction * it / 3 } +
                            fadeOut(tween(220)),
                    )
            },
            label = "glassStageTab",
        ) { currentTab ->
            when (currentTab) {
                GlassStagePanelTab.Lyrics -> GlassStageLyricsColumn(
                    lyrics, lyricSubLines, position, durationMs, isPlaying, lyricsChecked,
                    onSeekFraction, style, Modifier.fillMaxSize(),
                )
                GlassStagePanelTab.UpNext -> GlassStageQueueColumn(
                    queue, queueIndex, onJumpTo, style,
                    Modifier.fillMaxSize(),
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                GlassStageIconButton(
                    ink = ink,
                    size = buttonSize,
                    touchSize = buttonTouch,
                    active = lyricSubMode == "roman",
                    loading = lyricSubLoading && lyricSubMode == "roman",
                    description = stringResource(R.string.glass_stage_romanization),
                    onClick = { toggleSub("roman") },
                ) { Icon(Icons.Rounded.Language, null, tint = ink, modifier = Modifier.size(buttonIcon)) }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                GlassStageIconButton(
                    ink = ink,
                    size = buttonSize,
                    touchSize = buttonTouch,
                    active = lyricSubMode == "translate",
                    loading = lyricSubLoading && lyricSubMode == "translate",
                    description = stringResource(R.string.glass_stage_translate),
                    onClick = { toggleSub("translate") },
                ) { Icon(Icons.Rounded.Translate, null, tint = ink, modifier = Modifier.size(buttonIcon)) }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                LyricMotionStyleButton(enabled = true, discSize = buttonSize, iconSize = buttonIcon, themeAware = true, showActiveState = false, surface = LyricMotionStylePickerSurface.GlassStage)
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                GlassStageIconButton(
                    ink = ink,
                    size = buttonSize,
                    touchSize = buttonTouch,
                    active = false,
                    loading = false,
                    description = stringResource(R.string.settings),
                    onClick = onSettings,
                ) { Icon(Icons.Rounded.Settings, null, tint = ink, modifier = Modifier.size(buttonIcon)) }
            }
        }
    }
    }
}

@Composable
internal fun GlassStageIconButton(
    ink: Color,
    size: Dp = 40.dp,
    touchSize: Dp = size,
    active: Boolean,
    loading: Boolean,
    description: String,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    Box(
        Modifier.size(touchSize).clip(CircleShape)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                role = Role.Button
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(size).clip(CircleShape)
                .background(
                    if (active) ink.copy(alpha = 0.22f) else Color.Transparent,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    Modifier.size(18.dp), color = ink, strokeWidth = 2.dp,
                )
            } else icon()
        }
    }
}
