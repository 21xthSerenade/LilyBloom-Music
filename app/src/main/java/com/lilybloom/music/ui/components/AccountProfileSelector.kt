package com.lilybloom.music.ui.components

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.auth.GoogleAccountSession
import com.lilybloom.music.auth.YouTubeProfile
import com.lilybloom.music.data.LocalProfileAvatarStore
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.model.AVATAR_ART_PX
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.LilyMotion
import com.lilybloom.music.ui.components.iosPressScale
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.poster.loadPosterPhoto
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ProfileEntry(
    val account: GoogleAccountSession,
    val profile: YouTubeProfile,
)

private sealed interface AvatarDraft {
    data object Unchanged : AvatarDraft
    data object YouTube : AvatarDraft
    data class Local(val bitmap: Bitmap) : AvatarDraft
}

/** The local LilyBloom identity and account switcher, as a bottom sheet. */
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val nickname by ListenTogether.nicknameFlow.collectAsStateWithLifecycle()
    val localAvatarVersion by LocalProfileAvatarStore.version.collectAsStateWithLifecycle()
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val glassOn = LocalLiquidGlassEnabled.current && isGlassSupported()

    val entries = remember(accounts) {
        accounts.flatMap { account -> account.profiles.map { ProfileEntry(account, it) } }
    }
    val activeEntry = entries.firstOrNull {
        it.account.accountId == activeAccountId && it.profile.profileId == activeProfileId
    } ?: entries.firstOrNull()
    val otherEntries = entries.filterNot { it == activeEntry }
    val displayName = nickname.ifBlank { activeEntry?.profile?.name.orEmpty() }
    val activeHandle = activeEntry?.profile?.handle?.ifBlank {
        activeEntry.account.email.ifBlank {
            stringResource(
                if (activeEntry.profile.isBrandAccount) R.string.brand_account else R.string.personal,
            )
        }
    }.orEmpty()
    val savedLocalAvatar = remember(localAvatarVersion) { LocalProfileAvatarStore.model(context) }

    var managing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var nameDraft by remember { mutableStateOf("") }
    var avatarDraft by remember { mutableStateOf<AvatarDraft>(AvatarDraft.Unchanged) }
    var showPhotoChoices by remember { mutableStateOf(false) }
    var pickedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var saving by remember { mutableStateOf(false) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var sheetHeightPx by remember { mutableIntStateOf(0) }
    var dismissing by remember { mutableStateOf(false) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    val entrance = remember { Animatable(1f) }

    LaunchedEffect(sheetHeightPx, reduceAnimation) {
        if (sheetHeightPx <= 0 || dismissing) return@LaunchedEffect
        if (reduceAnimation) entrance.snapTo(0f)
        else entrance.animateTo(0f, LilyMotion.sheet())
    }

    fun dismissSheet(velocity: Float = 0f) {
        if (dismissing) return
        dismissing = true
        settleJob?.cancel()
        settleJob = scope.launch {
            if (reduceAnimation) {
                onDismiss()
            } else {
                val height = sheetHeightPx.coerceAtLeast(1).toFloat()
                animate(
                    initialValue = dragOffset,
                    targetValue = height,
                    initialVelocity = velocity,
                    animationSpec = spring(dampingRatio = 1f, stiffness = 300f),
                ) { value, _ -> dragOffset = value }
                onDismiss()
            }
        }
    }

    fun settleSheet(velocity: Float) {
        settleJob?.cancel()
        settleJob = scope.launch {
            if (reduceAnimation) {
                dragOffset = 0f
            } else {
                animate(
                    initialValue = dragOffset,
                    targetValue = 0f,
                    initialVelocity = velocity,
                    animationSpec = LilyMotion.sheet(),
                ) { value, _ -> dragOffset = value }
            }
        }
    }
    LaunchedEffect(entries.size) {
        if (entries.size <= 1) managing = false
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bitmap = loadPosterPhoto(context, uri, maxSide = COVER_DECODE_MAX_SIDE)
            if (bitmap != null) pickedBitmap = bitmap
        }
    }

    fun beginEditing() {
        nameDraft = displayName
        avatarDraft = AvatarDraft.Unchanged
        managing = false
        editing = true
    }

    fun cancelEditing() {
        focusManager.clearFocus()
        nameDraft = displayName
        avatarDraft = AvatarDraft.Unchanged
        showPhotoChoices = false
        pickedBitmap = null
        editing = false
    }

    fun saveEditing() {
        val chosenName = nameDraft.trim().take(80)
        if (chosenName.isBlank() || saving) return
        saving = true
        scope.launch {
            when (val draft = avatarDraft) {
                AvatarDraft.Unchanged -> Unit
                AvatarDraft.YouTube -> LocalProfileAvatarStore.reset(context)
                is AvatarDraft.Local -> LocalProfileAvatarStore.save(context, draft.bitmap)
            }
            ListenTogether.setNickname(chosenName)
            saving = false
            focusManager.clearFocus()
            avatarDraft = AvatarDraft.Unchanged
            editing = false
        }
    }

    BackHandler(enabled = !editing && !showPhotoChoices && pickedBitmap == null) { dismissSheet() }
    BackHandler(enabled = showPhotoChoices) { showPhotoChoices = false }
    BackHandler(enabled = editing && !showPhotoChoices && pickedBitmap == null) { cancelEditing() }

    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val surface = MaterialTheme.colorScheme.surface
    val dark = surface.luminance() < 0.5f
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
        modifier = modifier
            .fillMaxSize()
            .background(
                MaterialTheme.colorScheme.scrim.copy(
                    alpha = .48f * (1f - ((entrance.value * sheetHeightPx.coerceAtLeast(900) + dragOffset) /
                        sheetHeightPx.coerceAtLeast(900)).coerceIn(0f, 1f)),
                ),
            )
            .clickable(enabled = !editing, onClick = { dismissSheet() })
            .imePadding(),
    ) {
        Surface(
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = shape,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .onSizeChanged { sheetHeightPx = it.height }
                .offset {
                    IntOffset(
                        x = 0,
                        y = (entrance.value * sheetHeightPx.coerceAtLeast(900) + dragOffset).roundToInt(),
                    )
                }
                .shadow(elevation = 18.dp, shape = shape, clip = false)
                .clip(shape)
                .then(
                    if (reduceDynamicBlur) {
                        Modifier.background(MaterialTheme.colorScheme.surface)
                    } else {
                        Modifier.optimizedHazeEffect(state = hazeState, style = style)
                    },
                )
                .border(
                    0.5.dp,
                    if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.10f),
                    shape,
                )
                .liquidGlassRim(shape)
                .clickable(onClick = {}),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .animateContentSize(
                        animationSpec = if (reduceAnimation) {
                            spring(dampingRatio = 1f, stiffness = 10_000f)
                        } else {
                            LilyMotion.smooth()
                        },
                    )
                    .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .pointerInput(editing, reduceAnimation) {
                            if (editing) return@pointerInput
                            val tracker = VelocityTracker()
                            var rawDrag = 0f
                            detectVerticalDragGestures(
                                onDragStart = {
                                    settleJob?.cancel()
                                    tracker.resetTracking()
                                    rawDrag = if (dragOffset < 0f) {
                                        -(dragOffset * dragOffset) / 24f
                                    } else {
                                        dragOffset
                                    }
                                                                    },
                                onDragEnd = {
                                    val velocity = tracker.calculateVelocity().y
                                    val projected = dragOffset + velocity * 0.18f
                                    val dismissDistance = sheetHeightPx.coerceAtLeast(1) * 0.32f
                                    if (projected > dismissDistance || velocity > 1_400f) {
                                        dismissSheet(velocity)
                                    } else {
                                        settleSheet(velocity)
                                    }
                                },
                                onDragCancel = { settleSheet(0f) },
                            ) { change, amount ->
                                change.consume()
                                rawDrag += amount
                                tracker.addPosition(change.uptimeMillis, Offset(change.position.x, rawDrag))
                                dragOffset = if (rawDrag >= 0f) {
                                    rawDrag
                                } else {
                                    -sqrt(abs(rawDrag) * 24f)
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .width(38.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)),
                    )
                }

                ProfileHeader(
                    displayName = if (editing) nameDraft else displayName,
                    handle = activeHandle,
                    youtubeAvatar = activeEntry?.profile?.avatar,
                    localAvatar = savedLocalAvatar,
                    avatarDraft = avatarDraft,
                    editing = editing,
                    saving = saving,
                    onNameChange = { nameDraft = it.take(80) },
                    onEdit = ::beginEditing,
                    onCancel = ::cancelEditing,
                    onSave = ::saveEditing,
                    onPhotoClick = { showPhotoChoices = true },
                )

                AnimatedVisibility(
                    visible = !editing,
                    enter = fadeIn(tween(180)) + expandVertically(LilyMotion.smooth()),
                    exit = fadeOut(tween(120)) + shrinkVertically(LilyMotion.smooth()),
                ) {
                    Column {
                        if (otherEntries.isNotEmpty()) {
                            Spacer(Modifier.height(22.dp))
                            Text(
                                text = stringResource(R.string.account_list),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                            )
                            LazyColumn(
                                modifier = Modifier.heightIn(max = 264.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                items(
                                    otherEntries,
                                    key = { "${it.account.accountId}:${it.profile.profileId}" },
                                ) { entry ->
                                    OtherProfileRow(
                                        entry = entry,
                                        managing = managing,
                                        onClick = {
                                            if (managing) {
                                                onRemoveAccount(entry.account)
                                            } else {
                                                onSelect(entry.account, entry.profile)
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(22.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SelectorPill(
                                icon = SfIcons.Add,
                                label = stringResource(R.string.add_account),
                                enabled = true,
                                active = false,
                                onClick = onAddAccount,
                                modifier = Modifier.weight(1f),
                            )
                            SelectorPill(
                                icon = SfIcons.ManageAccounts,
                                label = stringResource(R.string.manage_accounts),
                                enabled = entries.size > 1,
                                active = managing,
                                onClick = { managing = !managing },
                                modifier = Modifier.weight(1f),
                            )
                            SelectorPill(
                                icon = SfIcons.Settings,
                                label = stringResource(R.string.settings),
                                enabled = true,
                                active = false,
                                onClick = onOpenSettings,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        if (showPhotoChoices) {
            PhotoChoicePopup(
                hazeState = hazeState,
                youtubeSelected = avatarDraft == AvatarDraft.YouTube ||
                    (avatarDraft == AvatarDraft.Unchanged && savedLocalAvatar == null),
                onGallery = {
                    showPhotoChoices = false
                    picker.launch(
                        PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.ImageOnly,
                        ),
                    )
                },
                onYouTube = {
                    avatarDraft = AvatarDraft.YouTube
                    showPhotoChoices = false
                },
                onDismiss = { showPhotoChoices = false },
            )
        }
    }

    pickedBitmap?.let { bitmap ->
        ProfilePhotoCropDialog(
            bitmap = bitmap,
            onDismiss = { pickedBitmap = null },
            onCropped = { cropped ->
                avatarDraft = AvatarDraft.Local(cropped)
                pickedBitmap = null
            },
        )
    }
}

@Composable
private fun ProfileHeader(
    displayName: String,
    handle: String,
    youtubeAvatar: String?,
    localAvatar: String?,
    avatarDraft: AvatarDraft,
    editing: Boolean,
    saving: Boolean,
    onNameChange: (String) -> Unit,
    onEdit: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onPhotoClick: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(editing) {
        if (editing) {
            kotlinx.coroutines.delay(260)
            focusRequester.requestFocus()
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
                .border(
                    0.5.dp,
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    CircleShape,
                )
                .clickable(enabled = editing, onClick = onPhotoClick),
            contentAlignment = Alignment.Center,
        ) {
            val draftBitmap = (avatarDraft as? AvatarDraft.Local)?.bitmap
            when {
                draftBitmap != null -> androidx.compose.foundation.Image(
                    bitmap = draftBitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (editing) Modifier.blur(5.dp) else Modifier),
                )
                avatarDraft == AvatarDraft.YouTube -> ProfileAvatarImage(
                    model = youtubeAvatar?.artworkAt(512),
                    editing = editing,
                )
                localAvatar != null -> ProfileAvatarImage(
                    model = localAvatar,
                    editing = editing,
                )
                else -> ProfileAvatarImage(
                    model = youtubeAvatar?.artworkAt(512),
                    editing = editing,
                )
            }
            if (editing) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.28f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.profile_photo),
                        tint = Color.White,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            if (editing) {
                BasicTextField(
                    value = displayName,
                    onValueChange = onNameChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { /* Done closes the keyboard; check saves. */ },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                )
            } else {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (handle.isNotBlank()) {
                Text(
                    text = handle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp, start = if (editing) 12.dp else 0.dp),
                )
            }
        }
        if (editing) {
            IconButton(onClick = onCancel, enabled = !saving) {
                Icon(
                    SfIcons.Close,
                    contentDescription = stringResource(R.string.cancel),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(21.dp),
                )
            }
            IconButton(onClick = onSave, enabled = !saving && displayName.isNotBlank()) {
                Icon(
                    SfIcons.Check,
                    contentDescription = stringResource(R.string.save),
                    tint = MaterialTheme.colorScheme.primary.copy(
                        alpha = if (displayName.isNotBlank()) 1f else 0.4f,
                    ),
                    modifier = Modifier.size(22.dp),
                )
            }
        } else {
            IconButton(onClick = onEdit) {
                Icon(
                    SfIcons.Pencil,
                    contentDescription = stringResource(R.string.edit_profile),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun ProfileAvatarImage(model: String?, editing: Boolean) {
    if (model == null) {
        Icon(
            SfIcons.AccountPlaceholder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(54.dp),
        )
    } else {
        AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .then(if (editing) Modifier.blur(5.dp) else Modifier),
        )
    }
}

@Composable
private fun OtherProfileRow(
    entry: ProfileEntry,
    managing: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
                .border(
                    0.5.dp,
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            val avatar = entry.profile.avatar
            if (avatar == null) {
                Icon(
                    SfIcons.AccountPlaceholder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(30.dp),
                )
            } else {
                AsyncImage(
                    model = avatar.artworkAt(AVATAR_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.profile.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                entry.profile.handle.ifBlank {
                    entry.account.email.ifBlank {
                        stringResource(
                            if (entry.profile.isBrandAccount) {
                                R.string.brand_account
                            } else {
                                R.string.personal
                            },
                        )
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (managing) {
            Text(
                stringResource(R.string.sign_out),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.10f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun SelectorPill(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val background by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.onSurface.copy(
            alpha = when {
                !enabled -> 0.035f
                active -> 0.14f
                else -> 0.07f
            },
        ),
        animationSpec = tween(200),
        label = "selectorPillBackground",
    )
    val contentAlpha = if (enabled) 1f else 0.38f
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    Column(
        modifier = modifier
            .height(78.dp)
            .clip(RoundedCornerShape(24.dp))
            .iosPressScale(interaction, 0.97f, reduceAnimation)
            .background(
                if (pressed && enabled) {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
                } else {
                    background
                },
            )
            .border(
                0.5.dp,
                MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 0.10f else 0.05f),
                RoundedCornerShape(24.dp),
            )
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = label }
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
            modifier = Modifier.size(23.dp),
        )
        Spacer(Modifier.height(7.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 15.sp),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
private fun PhotoChoicePopup(
    hazeState: HazeState,
    youtubeSelected: Boolean,
    onGallery: () -> Unit,
    onYouTube: () -> Unit,
    onDismiss: () -> Unit,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val shape = RoundedCornerShape(ALERT_CORNER)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SCRIM_COLOR)
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .iosPopupEntrance(reduceAnimation)
                .width(ALERT_WIDTH)
                .clip(shape)
                .then(
                    if (reduceDynamicBlur) {
                        Modifier.background(MaterialTheme.colorScheme.surface)
                    } else {
                        Modifier.optimizedHazeEffect(
                            state = hazeState,
                            style = HazeMaterials.regular(MaterialTheme.colorScheme.surface),
                        )
                    },
                )
                .clickable(onClick = {}),
        ) {
            Text(
                text = stringResource(R.string.profile_photo),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.W600,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
            )
            AlertRule()
            AlertAction(
                label = stringResource(R.string.poster_arrange_gallery),
                emphasised = false,
                onClick = onGallery,
            )
            AlertRule()
            AlertAction(
                label = stringResource(R.string.youtube_profile_photo),
                emphasised = youtubeSelected,
                enabled = !youtubeSelected,
                onClick = onYouTube,
            )
            AlertRule()
            AlertAction(
                label = stringResource(R.string.cancel),
                emphasised = false,
                onClick = onDismiss,
            )
        }
    }
}

@Composable
private fun ProfilePhotoCropDialog(
    bitmap: Bitmap,
    onDismiss: () -> Unit,
    onCropped: (Bitmap) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var crop by remember(bitmap) { mutableStateOf<CoverCropTransform?>(null) }
    var cropFramePx by remember(bitmap) { mutableFloatStateOf(0f) }
    var saving by remember(bitmap) { mutableStateOf(false) }

    fun finish() {
        val transform = crop ?: return
        if (saving || cropFramePx <= 0f) return
        saving = true
        scope.launch {
            val cropped = withContext(Dispatchers.Default) {
                cropCoverBitmap(bitmap, transform, cropFramePx)
            }
            saving = false
            if (cropped != null) onCropped(cropped) else onDismiss()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        BackHandler(enabled = !saving) { onDismiss() }
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss, enabled = !saving) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Text(
                    text = stringResource(R.string.profile_photo),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = ::finish, enabled = !saving) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.save),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
            Text(
                text = stringResource(R.string.playlist_cover_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 16.dp),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp),
                contentAlignment = Alignment.Center,
            ) {
                CoverCropFrame(
                    bitmap = bitmap,
                    transform = crop,
                    onTransformChange = { crop = it },
                    onFramePxChange = { cropFramePx = it },
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .clip(CircleShape),
                )
            }
        }
    }
}
