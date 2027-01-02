package com.lilybloom.music.ui.components

import com.lilybloom.music.sharedui.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController

/** True where a search field sits on a surface its host draws — the top bar's pill. */
val LocalSearchFieldOnSurface = staticCompositionLocalOf { false }

/** The pill-shaped search field used at the top of the search page. */
@Composable
fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    focusRequester: FocusRequester = remember { FocusRequester() },
    /** What the empty field says it is for — the one part that changes per screen. */
    placeholder: String = stringResource(Res.string.search_hint),
    modifier: Modifier = Modifier,
    /** Plain surfaceVariant field in the settings cards' own material. */
    neutral: Boolean = false,
    /** Host material for the neutral field, replacing its plain surface. */
    neutralSurface: Modifier? = null,
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scheme = MaterialTheme.colorScheme
    val onSurface = LocalSearchFieldOnSurface.current
    var focused by remember { mutableStateOf(false) }
    val submit = {
        onSubmit()
        focusManager.clearFocus()
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onSurface) {
                    Modifier.fillMaxHeight()
                } else if (neutral) {
                    Modifier
                        .height(48.dp)
                        .then(
                            neutralSurface ?: Modifier
                                .background(scheme.surfaceVariant, CircleShape)
                                .border(
                                    1.dp,
                                    scheme.outline.copy(alpha = 0.35f),
                                    CircleShape,
                                ),
                        )
                } else {
                    Modifier
                        .height(56.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    scheme.surfaceVariant.copy(alpha = 0.62f),
                                    scheme.secondary.copy(alpha = 0.14f),
                                    scheme.tertiary.copy(alpha = 0.16f),
                                ),
                            ),
                            CircleShape,
                        )
                        .border(
                            width = 1.dp,
                            color = if (focused) {
                                scheme.secondary.copy(alpha = 0.75f)
                            } else {
                                scheme.outline.copy(alpha = 0.55f)
                            },
                            shape = CircleShape,
                        )
                },
            )
            .padding(start = if (neutral) 8.dp else 10.dp, end = if (neutral) 12.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.Search,
            contentDescription = stringResource(Res.string.search),
            tint = when {
                neutral -> scheme.onSurfaceVariant
                query.isBlank() -> scheme.secondary
                else -> Color.Black
            },
            modifier = Modifier
                .size(if (neutral) 32.dp else 38.dp)
                .clip(CircleShape)
                .then(
                    if (neutral) {
                        Modifier
                    } else {
                        Modifier.background(
                            if (query.isBlank()) {
                                scheme.secondary.copy(alpha = 0.14f)
                            } else {
                                scheme.secondary
                            },
                            CircleShape,
                        )
                    },
                )
                .clickable(enabled = query.isNotBlank(), onClick = submit)
                .padding(if (neutral) 6.dp else 9.dp),
        )
        Spacer(Modifier.width(if (neutral) 4.dp else 10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onBackground,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .focusRequester(focusRequester),
            )
        }
        if (query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(scheme.surfaceVariant.copy(alpha = 0.7f), CircleShape)
                    .clickable {
                        onQueryChange("")
                        focusRequester.requestFocus()
                        keyboardController?.show()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = stringResource(Res.string.clear_search),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
