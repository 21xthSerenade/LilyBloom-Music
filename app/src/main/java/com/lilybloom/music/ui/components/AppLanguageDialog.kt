package com.lilybloom.music.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.R
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.sources.addon.AddonAuth
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import java.util.Locale

/** Language tag, localized name, and its own name (endonym). */
data class AppLanguage(val tag: String, val nameRes: Int, val endonym: String)

val SUPPORTED_LANGUAGES = listOf(
    AppLanguage("en", R.string.english, "English"),
    AppLanguage("es", R.string.spanish, "Español"),
    AppLanguage("fr", R.string.french, "Français"),
    AppLanguage("de", R.string.german, "Deutsch"),
    AppLanguage("pl", R.string.polish, "Polski"),
    AppLanguage("pt", R.string.portuguese, "Português"),
    AppLanguage("id", R.string.indonesian, "Bahasa Indonesia"),
    AppLanguage("hi", R.string.hindi, "हिन्दी"),
    AppLanguage("ja", R.string.japanese, "日本語"),
    AppLanguage("ru", R.string.russian, "Русский"),
    AppLanguage("zh-CN", R.string.chinese_simplified, "简体中文"),
    AppLanguage("zh-TW", R.string.chinese_traditional, "繁體中文"),
    AppLanguage("zh-HK", R.string.chinese_hong_kong, "繁體中文（香港）"),
    AppLanguage("it", R.string.italian, "Italiano"),
    AppLanguage("tr", R.string.turkish, "Türkçe"),
    AppLanguage("th", R.string.thai, "ไทย"),
    AppLanguage("vi", R.string.vietnamese, "Tiếng Việt"),
    AppLanguage("ko", R.string.korean, "한국어"),
    AppLanguage("sv", R.string.swedish, "Svenska"),
    AppLanguage("ar", R.string.arabic, "العربية"),
    AppLanguage("nl", R.string.dutch, "Nederlands"),
)

fun languageDisplayNameRes(languageTag: String): Int {
    val norm = com.lilybloom.music.data.LocaleTags.canonicalAppTag(languageTag)
    return SUPPORTED_LANGUAGES.firstOrNull {
        com.lilybloom.music.data.LocaleTags.canonicalAppTag(it.tag) == norm
    }?.nameRes ?: R.string.english
}


/** Applies [tag] and restarts the whole app process. */
internal fun applyAppLanguageAndRestart(context: Context, tag: String) {
    val canonicalTag = com.lilybloom.music.data.LocaleTags.canonicalAppTag(tag)
    com.lilybloom.music.AppLocale.store(context, canonicalTag)
    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(canonicalTag))
    restartApp(context)
}

/** Persists follow-system, clears per-app locales, and restarts. */
internal fun applyFollowSystemAndRestart(context: Context) {
    com.lilybloom.music.AppLocale.store(
        context,
        com.lilybloom.music.data.LocaleTags.FOLLOW_SYSTEM,
    )
    AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
    restartApp(context)
}

private fun restartApp(context: Context) {
    var ctx: Context? = context
    while (ctx is ContextWrapper && ctx !is Activity) ctx = ctx.baseContext
    val activity = ctx as? Activity
    val component = activity?.componentName
    if (component != null) {
        val restart = Intent.makeRestartActivityTask(component)
        context.startActivity(restart)
        activity.finish()
    }
    Runtime.getRuntime().exit(0)
}

/** How much of the screen the list may take before it scrolls inside the card. */
private val LANGUAGE_LIST_MAX_HEIGHT = 340.dp

/** Taps on the title that open the hidden tester-code field. */
private const val TESTER_TAPS = 10

/** A pause longer than this between taps starts the count again. */
private const val TESTER_TAP_GAP_MS = 2_000L

/** Same frosted iOS alert as [LyricsSourcesDialog]. */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun AppLanguageDialog(
    hazeState: HazeState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var titleTaps by remember { mutableIntStateOf(0) }
    var lastTapAt by remember { mutableLongStateOf(0L) }
    var showTesterCode by remember { mutableStateOf(false) }
    if (showTesterCode) {
        TesterCodeAlert(hazeState = hazeState, onDismiss = onDismiss)
        return
    }

    val shape = RoundedCornerShape(ALERT_CORNER)
    val storedTag = com.lilybloom.music.AppLocale.storedTag(context)
    val appCompatTag = AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
    val followSystem = storedTag == com.lilybloom.music.data.LocaleTags.FOLLOW_SYSTEM ||
        (storedTag == null && appCompatTag == null)
    val currentLanguage = com.lilybloom.music.data.LocaleTags.canonicalAppTag(
        storedTag?.takeIf { it != com.lilybloom.music.data.LocaleTags.FOLLOW_SYSTEM }
            ?: appCompatTag
            ?: Locale.getDefault().toLanguageTag(),
    )
    val systemLanguage = com.lilybloom.music.data.LocaleTags.resolveSystemTag(
        android.content.res.Resources.getSystem().configuration.locales.let { list ->
            (0 until list.size()).map { list.get(it).toLanguageTag() }
        },
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SCRIM_COLOR)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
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
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {},
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 19.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.app_language),
                    modifier = Modifier.clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                    ) {
                        val now = System.currentTimeMillis()
                        titleTaps = if (now - lastTapAt > TESTER_TAP_GAP_MS) 1 else titleTaps + 1
                        lastTapAt = now
                        if (titleTaps >= TESTER_TAPS) showTesterCode = true
                    },
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.W600,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.app_language_description),
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
            }

            LazyColumn(modifier = Modifier.heightIn(max = LANGUAGE_LIST_MAX_HEIGHT)) {
                item(key = "follow-system") {
                    AlertRule()
                    LanguageRow(
                        label = stringResource(R.string.follow_system),
                        subtitle = SUPPORTED_LANGUAGES.firstOrNull {
                            it.tag == systemLanguage
                        }?.endonym,
                        selected = followSystem,
                        onClick = {
                            if (followSystem) onDismiss()
                            else applyFollowSystemAndRestart(context)
                        },
                    )
                }
                items(SUPPORTED_LANGUAGES, key = { it.tag }) { language ->
                    AlertRule()
                    LanguageRow(
                        label = language.endonym,
                        subtitle = null,
                        selected = !followSystem &&
                            com.lilybloom.music.data.LocaleTags.canonicalAppTag(language.tag) == currentLanguage,
                        onClick = {
                            if (!followSystem &&
                                com.lilybloom.music.data.LocaleTags.canonicalAppTag(language.tag) == currentLanguage
                            ) {
                                onDismiss()
                            } else {
                                applyAppLanguageAndRestart(context, language.tag)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun LanguageRow(label: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ACTION_HEIGHT)
            .background(
                if (pressed) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f) else Color.Transparent,
            )
            .clickable(
                indication = null,
                interactionSource = interactionSource,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

/** The hidden field itself. */
@Composable
private fun TesterCodeAlert(hazeState: HazeState, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val saved = remember { AddonAuth.hasTesterCode() }
    var input by remember { mutableStateOf("") }
    TextValueAlert(
        hazeState = hazeState,
        title = stringResource(R.string.tester_code_title),
        message = stringResource(if (saved) R.string.tester_code_message_saved else R.string.tester_code_message),
        placeholder = stringResource(R.string.tester_code_placeholder),
        value = input,
        onValueChange = { input = it },
        saveEnabled = AddonAuth.normalizeTesterCode(input).isNotEmpty(),
        onSave = {
            if (AddonAuth.normalizeTesterCode(input).isNotEmpty()) {
                AddonAuth.setTesterCode(input)
                android.widget.Toast.makeText(context, R.string.tester_code_saved, android.widget.Toast.LENGTH_SHORT).show()
                onDismiss()
            }
        },
        onRemove = if (saved) {
            {
                AddonAuth.setTesterCode(null)
                android.widget.Toast.makeText(context, R.string.tester_code_removed, android.widget.Toast.LENGTH_SHORT).show()
                onDismiss()
            }
        } else {
            null
        },
        onDismiss = onDismiss,
    )
}
