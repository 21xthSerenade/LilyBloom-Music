package com.lilybloom.music.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.tv.components.TvArtwork
import com.lilybloom.music.ui.tv.components.TvTabIcon
import com.lilybloom.music.ui.tv.components.TvTabPill
import com.lilybloom.music.ui.tv.components.tvClick
import com.lilybloom.music.ui.tv.components.tvLift
import com.lilybloom.music.ui.tv.theme.TvGlass
import kotlinx.coroutines.delay

/** The Apple Music tvOS tab bar: a translucent capsule centred at the top holding the four. */
@Composable
internal fun TvTopBar(
    destination: TvDestination,
    viewModel: MainViewModel,
    tabFocus: FocusRequester,
    contentFocus: FocusRequester,
    onSelect: (TvDestination) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val googleAccounts by viewModel.googleAccounts.collectAsState()
    val activeAccountId by viewModel.activeAccountId.collectAsState()
    val activeProfileId by viewModel.activeProfileId.collectAsState()
    val account by viewModel.account.collectAsState()
    val signedIn by viewModel.signedIn.collectAsState()

    val avatarUrl = remember(googleAccounts, activeAccountId, activeProfileId, account) {
        googleAccounts.firstOrNull { it.accountId == activeAccountId }
            ?.profiles?.firstOrNull { it.profileId == activeProfileId }
            ?.avatar
            ?: account?.thumbnailUrl
    }

    val downToContent = Modifier.focusProperties { down = contentFocus }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 18.dp, start = 38.dp, end = 38.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_lily_white),
            contentDescription = "LilyBloom Music",
            tint = TvGlass.TextPrimary,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .height(21.dp)
                .aspectRatio(730f / 484f),
        )
        TvAvatarButton(
            imageUrl = if (signedIn) avatarUrl else null,
            onClick = onOpenAccount,
            modifier = Modifier.align(Alignment.CenterEnd).then(downToContent),
        )
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .clip(CircleShape)
                .background(TvGlass.Bar)
                .padding(4.dp)
                .focusRestorer(tabFocus)
                .focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(
                TvDestination.HOME,
                TvDestination.EXPLORE,
                TvDestination.LIBRARY,
                TvDestination.PARTY,
                TvDestination.GUESS,
                TvDestination.REPLAY,
            ).forEach { tab ->
                val interaction = remember { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                LaunchedEffect(focused) {
                    if (focused && destination != tab) {
                        delay(140)
                        onSelect(tab)
                    }
                }
                TvTabPill(
                    label = tab.label,
                    selected = destination == tab,
                    interactionSource = interaction,
                    onClick = { onSelect(tab) },
                    modifier = downToContent.then(if (destination == tab) Modifier.focusRequester(tabFocus) else Modifier),
                )
            }
            TvTabPill(
                label = "Now Playing",
                selected = false,
                modifier = downToContent,
                onClick = onOpenNowPlaying,
            )
            TvTabIcon(
                icon = Icons.Rounded.Search,
                contentDescription = "Search",
                selected = destination == TvDestination.SEARCH,
                onClick = { onSelect(TvDestination.SEARCH) },
                modifier = downToContent.then(if (destination == TvDestination.SEARCH) Modifier.focusRequester(tabFocus) else Modifier),
            )
            TvTabIcon(
                icon = Icons.Rounded.Settings,
                contentDescription = "Settings",
                selected = destination == TvDestination.SETTINGS,
                onClick = { onSelect(TvDestination.SETTINGS) },
                modifier = downToContent.then(if (destination == TvDestination.SETTINGS) Modifier.focusRequester(tabFocus) else Modifier),
            )
        }
    }
}

/** The account's picture at the bar's leading edge; opens Account. */
@Composable
private fun TvAvatarButton(
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(32.dp)
            .tvLift(interaction, CircleShape, focusedScale = 1.15f, elevation = 8.dp)
            .tvClick(interaction, onClick = onClick)
            .background(TvGlass.Fill),
        contentAlignment = Alignment.Center,
    ) {
        if (imageUrl.isNullOrBlank()) {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = "Account",
                tint = TvGlass.TextSecondary,
                modifier = Modifier.size(18.dp),
            )
        } else {
            TvArtwork(url = imageUrl, px = 256, shape = CircleShape, modifier = Modifier.fillMaxSize())
        }
    }
}

/** The LilyBloom Music mark, for the few places that show the app itself. */
@Composable
fun TvAppMark(modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 96.dp) {
    Box(
        modifier = modifier
            .size(size)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(size * 0.225f))
            .background(
                Brush.linearGradient(listOf(Color(0xFFFF5468), Color(0xFFE3173A))),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_lily_white),
            contentDescription = "LilyBloom Music",
            tint = Color.White,
            modifier = Modifier.size(size * 0.52f),
        )
    }
}
