package com.lilybloom.music.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.R
import com.lilybloom.music.data.proxy.ProxyConfig
import com.lilybloom.music.data.proxy.ProxyMode
import com.lilybloom.music.data.proxy.ProxyProtocol
import com.lilybloom.music.data.proxy.ProxyTester
import com.lilybloom.music.data.proxy.ProxyValidationError
import com.lilybloom.music.data.proxy.SourceProxy
import com.lilybloom.music.data.proxy.isValidProxyHost
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.sources.SourceConfig
import com.lilybloom.music.data.sources.SourceRegistry
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import kotlinx.coroutines.launch

/** The app-wide proxy editor, opened from Settings > Network. */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun GlobalProxyEditorAlert(
    hazeState: HazeState,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved = AppSettings.proxyConfig
    var draft by remember { mutableStateOf(GlobalProxyDraft.from(saved)) }
    var testing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<ProxyStatus?>(null) }

    val validation = draft.validationError()
    val canSave = !testing && validation == null
    val canTest = canSave && draft.enabled

    AlertScaffold(hazeState = hazeState, onDismiss = { if (!testing) onDismiss() }) {
        ProxyAlertBody(
            title = stringResource(R.string.proxy),
            description = stringResource(R.string.proxy_subtitle),
            status = status,
        ) {
            ProxyToggleRow(
                checked = draft.enabled,
                onCheckedChange = { draft = draft.copy(enabled = it); status = null },
            )
            Spacer(Modifier.height(12.dp))
            ProxyEndpointFields(
                protocol = draft.protocol,
                onProtocol = { draft = draft.copy(protocol = it); status = null },
                host = draft.host,
                onHost = { draft = draft.copy(host = it); status = null },
                port = draft.port,
                onPort = { draft = draft.copy(port = it.filter(Char::isDigit)); status = null },
                username = draft.username,
                onUsername = { draft = draft.copy(username = it); status = null },
                password = draft.password,
                onPassword = { draft = draft.copy(password = it); status = null },
                enabled = !testing,
            )
            if (draft.protocol == ProxyProtocol.HTTPS) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.proxy_https_note),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            validation?.let {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = validationText(it),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        AlertRule()
        AlertAction(
            label = if (testing) stringResource(R.string.proxy_testing) else stringResource(R.string.proxy_test),
            emphasised = false,
            enabled = canTest,
            onClick = {
                testing = true
                status = null
                scope.launch {
                    val result = ProxyTester.test(draft.toConfig())
                    testing = false
                    status = result.toStatus(context)
                }
            },
        )
        AlertRule()
        AlertAction(
            label = stringResource(R.string.proxy_save),
            emphasised = true,
            enabled = canSave,
            onClick = {
                AppSettings.setProxyConfig(draft.toConfig())
                onDismiss()
            },
        )
        AlertRule()
        AlertAction(
            label = stringResource(R.string.proxy_reset),
            emphasised = false,
            enabled = !testing,
            onClick = {
                draft = GlobalProxyDraft()
                status = null
            },
        )
        AlertRule()
        AlertAction(
            label = stringResource(R.string.cancel),
            emphasised = false,
            enabled = !testing,
            onClick = onDismiss,
        )
    }
}

/** One addon's proxy editor, opened from its row on Sources. */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun SourceProxyEditorAlert(
    hazeState: HazeState,
    config: SourceConfig,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var draft by remember(config.id) { mutableStateOf(SourceProxyDraft.from(config.proxy)) }
    var testing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<ProxyStatus?>(null) }

    val validation = draft.validationError()
    val canSave = !testing && validation == null
    val canTest = !testing && validation == null

    AlertScaffold(hazeState = hazeState, onDismiss = { if (!testing) onDismiss() }) {
        ProxyAlertBody(
            title = stringResource(R.string.source_proxy),
            description = config.displayName,
            status = status,
        ) {
            Text(
                text = stringResource(R.string.proxy_mode),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.W600),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            PillSegmentedControl(
                options = listOf(
                    modeLabel(ProxyMode.INHERIT),
                    modeLabel(ProxyMode.DIRECT),
                    modeLabel(ProxyMode.CUSTOM),
                ),
                selectedIndex = draft.mode.ordinal,
                onSelect = {
                    draft = draft.copy(mode = ProxyMode.entries[it])
                    status = null
                },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = modeDetail(draft.mode),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (draft.mode == ProxyMode.CUSTOM) {
                Spacer(Modifier.height(12.dp))
                ProxyEndpointFields(
                    protocol = draft.protocol,
                    onProtocol = { draft = draft.copy(protocol = it); status = null },
                    host = draft.host,
                    onHost = { draft = draft.copy(host = it); status = null },
                    port = draft.port,
                    onPort = { draft = draft.copy(port = it.filter(Char::isDigit)); status = null },
                    username = draft.username,
                    onUsername = { draft = draft.copy(username = it); status = null },
                    password = draft.password,
                    onPassword = { draft = draft.copy(password = it); status = null },
                    enabled = !testing,
                )
                if (draft.protocol == ProxyProtocol.HTTPS) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.proxy_https_note),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                validation?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = validationText(it),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        AlertRule()
        AlertAction(
            label = if (testing) stringResource(R.string.proxy_testing) else stringResource(R.string.source_proxy_test),
            emphasised = false,
            enabled = canTest,
            onClick = {
                testing = true
                status = null
                val target = testTarget(config)
                scope.launch {
                    val result = when (draft.mode) {
                        ProxyMode.INHERIT ->
                            ProxyTester.test(AppSettings.proxyConfig.takeIf { it.enabled }, target)
                        ProxyMode.DIRECT -> ProxyTester.test(null, target)
                        ProxyMode.CUSTOM -> ProxyTester.test(draft.toSourceProxy().customConfig(), target)
                    }
                    testing = false
                    status = result.toStatus(context)
                }
            },
        )
        AlertRule()
        AlertAction(
            label = stringResource(R.string.proxy_save),
            emphasised = true,
            enabled = canSave,
            onClick = {
                SourceRegistry.config(config.id)?.let { latest ->
                    SourceRegistry.update(latest.copy(proxy = draft.toSourceProxy()))
                }
                onSaved()
            },
        )
        AlertRule()
        AlertAction(
            label = stringResource(R.string.proxy_reset),
            emphasised = false,
            enabled = !testing,
            onClick = {
                draft = SourceProxyDraft()
                status = null
            },
        )
        AlertRule()
        AlertAction(
            label = stringResource(R.string.cancel),
            emphasised = false,
            enabled = !testing,
            onClick = onDismiss,
        )
    }
}

internal data class ProxyStatus(val message: String, val good: Boolean)

private data class GlobalProxyDraft(
    val enabled: Boolean = false,
    val protocol: ProxyProtocol = ProxyProtocol.HTTP,
    val host: String = "",
    val port: String = "",
    val username: String = "",
    val password: String = "",
) {
    fun toConfig(): ProxyConfig = ProxyConfig(
        enabled = enabled,
        protocol = protocol,
        host = host.trim(),
        port = port.toIntOrNull() ?: 0,
        username = username.trim(),
        password = password,
    )

    fun validationError(): ProxyValidationError? {
        if (!enabled) return null
        if (host.isBlank()) return ProxyValidationError.HOST_REQUIRED
        if (!isValidProxyHost(host)) return ProxyValidationError.HOST_INVALID
        if (port.isBlank()) return ProxyValidationError.PORT_REQUIRED
        val number = port.toIntOrNull() ?: return ProxyValidationError.PORT_INVALID
        if (number !in 1..65535) return ProxyValidationError.PORT_INVALID
        return null
    }

    companion object {
        fun from(config: ProxyConfig) = GlobalProxyDraft(
            enabled = config.enabled,
            protocol = config.protocol,
            host = config.host,
            port = config.port.takeIf { it != 0 }?.toString().orEmpty(),
            username = config.username,
            password = config.password,
        )
    }
}

private data class SourceProxyDraft(
    val mode: ProxyMode = ProxyMode.INHERIT,
    val protocol: ProxyProtocol = ProxyProtocol.HTTP,
    val host: String = "",
    val port: String = "",
    val username: String = "",
    val password: String = "",
) {
    fun toSourceProxy(): SourceProxy = SourceProxy(
        mode = mode,
        protocol = protocol,
        host = host.trim(),
        port = port.toIntOrNull() ?: 0,
        username = username.trim(),
        password = password,
    )

    fun validationError(): ProxyValidationError? {
        if (mode != ProxyMode.CUSTOM) return null
        if (host.isBlank()) return ProxyValidationError.HOST_REQUIRED
        if (!isValidProxyHost(host)) return ProxyValidationError.HOST_INVALID
        if (port.isBlank()) return ProxyValidationError.PORT_REQUIRED
        val number = port.toIntOrNull() ?: return ProxyValidationError.PORT_INVALID
        if (number !in 1..65535) return ProxyValidationError.PORT_INVALID
        return null
    }

    companion object {
        fun from(proxy: SourceProxy) = SourceProxyDraft(
            mode = proxy.mode,
            protocol = proxy.protocol,
            host = proxy.host,
            port = proxy.port.takeIf { it != 0 }?.toString().orEmpty(),
            username = proxy.username,
            password = proxy.password,
        )
    }
}

