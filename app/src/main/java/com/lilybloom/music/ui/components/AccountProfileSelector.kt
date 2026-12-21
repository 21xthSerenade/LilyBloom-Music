package com.lilybloom.music.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import com.lilybloom.music.ui.icons.SfIcons
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.auth.GoogleAccountSession
import com.lilybloom.music.auth.YouTubeProfile
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.model.AVATAR_ART_PX
import com.lilybloom.music.data.model.artworkAt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials

/**
 * The profile popup under the top-right avatar: switch account, add an
 * account, manage the signed-in accounts, or step into Settings.
 *
 * A floating card anchored to the corner the avatar sits in, in the app's
 * own material: frosted over the page, and while Liquid Glass is on in
 * Appearance the frost thins and the glass rim joins it, so the popup
 * belongs to the same surface family as the bars. The accent is neutral
 * in both themes — the selected profile is a soft neutral pill with an
 * inverted check, never the theme's tinted container colour.
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun AccountProfileSelector(
    accounts: List<GoogleAccountSession>,
    activeAccountId: String?,
    activeProfileId: String?,
    hazeState: HazeState,
    onSelect: (GoogleAccountSession, YouTubeProfile) -> Unit,
    onAddAccount: () -> Unit,
    onRemoveAccount: (GoogleAccountSession) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var managing by remember { mutableStateOf(false) }
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val glassOn = LocalLiquidGlassEnabled.current && isGlassSupported()
    val shape = MaterialTheme.shapes.extraLarge
    val surface = MaterialTheme.colorScheme.surface
    val dark = surface.luminance() < 0.5f
    // The thin material lets too much of the page through behind the text. Dark
    // mode gets a black wash over it; light mode a white one, which keeps the
    // dark text readable over a busy cover instead of muddying it. Liquid
    // glass thins the wash back: the rim carries the edge, and more of the
    // page showing through is the point of the material.
    val material = HazeMaterials.thin(surface)
    val style = remember(material, dark, glassOn) {
        val wash = when {
            glassOn && dark -> 0.20f
            glassOn -> 0.22f
            dark -> 0.38f
            else -> 0.40f
        }
        HazeStyle(
            backgroundColor = material.backgroundColor,
            tints = material.tints + HazeTint(
                if (dark) Color.Black.copy(alpha = wash) else Color.White.copy(alpha = wash),
            ),
            blurRadius = material.blurRadius,
            noiseFactor = material.noiseFactor,
            fallbackTint = material.fallbackTint,
        )
    }
    Box(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = .48f))
            .clickable(onClick = onDismiss),
    ) {
        Surface(
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = shape,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 56.dp, start = 40.dp, end = 16.dp)
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .shadow(elevation = 18.dp, shape = shape, clip = false)
                .clip(shape)
                .then(
                    if (reduceDynamicBlur) {
                        Modifier.background(MaterialTheme.colorScheme.surface)
                    } else {
                        Modifier.optimizedHazeEffect(
                            state = hazeState,
                            style = style,
                        )
                    },
                )
                // The same hairline the mini player and the nav bar wear,
                // and the liquid glass rim over it while glass is on.
                .border(
                    0.5.dp,
                    // White on dark like the bars; a light surface has nothing
                    // for a white hairline to show against.
                    if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.10f),
                    shape,
                )
                .liquidGlassRim(shape)
                .clickable(onClick = {}),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp),
            ) {
                item {
                    Text(
                        stringResource(R.string.switch_account),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 12.dp, top = 18.dp, end = 12.dp, bottom = 2.dp),
                    )
                }
                accounts.forEach { account ->
                    item {
                        Text(
                            account.email.ifBlank {
                                account.name.ifBlank { stringResource(R.string.accounts) }
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 12.dp, top = 14.dp, end = 12.dp, bottom = 6.dp),
                        )
                    }
                    items(account.profiles.size) { index ->
                        val profile = account.profiles[index]
                        ProfileRow(
                            profile,
                            account.accountId == activeAccountId &&
                                profile.profileId == activeProfileId,
                            managing,
                            { onSelect(account, profile); onDismiss() },
                            { onRemoveAccount(account) },
                        )
                    }
                }
                item {
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                    Spacer(Modifier.height(6.dp))
                }
                item {
                    SelectorAction(
                        SfIcons.Add,
                        stringResource(R.string.add_account),
                        onClick = onAddAccount,
                    )
                }
                item {
                    SelectorAction(
                        SfIcons.Close,
                        stringResource(R.string.manage_accounts),
                        active = managing,
                    ) { managing = !managing }
                }
                item {
                    SelectorAction(
                        SfIcons.Settings,
                        stringResource(R.string.settings),
                        onClick = onOpenSettings,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileRow(
    profile: YouTubeProfile,
    selected: Boolean,
    managing: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val description = stringResource(if (selected) R.string.selected_account else R.string.switch_account)
    val rowShape = RoundedCornerShape(18.dp)
    val rowBackground by animateColorAsState(
        targetValue = if (selected && !managing) {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(220),
        label = "profileRowBackground",
    )
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .clip(rowShape)
            .background(rowBackground)
            .clickable(role = Role.RadioButton, onClick = if (managing) onRemove else onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (profile.avatar != null) {
            AsyncImage(
                profile.avatar.artworkAt(AVATAR_ART_PX),
                null,
                Modifier.size(44.dp).clip(CircleShape).border(
                    0.5.dp,
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    CircleShape,
                ),
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(
                Modifier.size(44.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    SfIcons.AccountPlaceholder,
                    null,
                    Modifier.size(30.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                profile.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                profile.handle.ifBlank {
                    stringResource(
                        if (profile.isBrandAccount) R.string.brand_account else R.string.personal,
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected && !managing) {
            // The neutral selected mark: an inverted disc, as the studios'
            // chosen state wears, rather than a tinted check.
            Box(
                Modifier.size(26.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Check,
                    stringResource(R.string.selected_account),
                    tint = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        if (managing) {
            Text(
                stringResource(R.string.sign_out),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.10f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun SelectorAction(
    icon: ImageVector,
    label: String,
    iconSize: Dp = 21.dp,
    /** The action's mode is on (managing): the row lifts like a selected row. */
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val rowShape = RoundedCornerShape(18.dp)
    val rowBackground by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(220),
        label = "selectorActionBackground",
    )
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .clip(rowShape)
            .background(rowBackground)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A neutral tile in the avatars' column, as a settings row wears,
        // so the labels line up with the names above.
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                    RoundedCornerShape(12.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(iconSize), tint = MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.width(14.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (active) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
        } else {
            Icon(
                SfIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
