package com.lilybloom.music.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.R
import com.lilybloom.music.data.proxy.ProxyMode
import com.lilybloom.music.data.proxy.ProxyProtocol
import com.lilybloom.music.data.proxy.ProxyTester
import com.lilybloom.music.data.proxy.ProxyValidationError
import com.lilybloom.music.data.sources.SourceConfig
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.addon.AddonClient

@Composable
internal fun ProxyAlertBody(
    title: String,
    description: String,
    status: ProxyStatus?,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 19.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.W600),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = status?.message ?: description,
            modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
            color = when {
                status == null -> MaterialTheme.colorScheme.onSurface
                status.good -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.error
            },
            textAlign = TextAlign.Center,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            content()
        }
    }
}

@Composable
internal fun ProxyToggleRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.proxy_enable),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.proxy_enable_subtitle),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        IosSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
internal fun ProxyEndpointFields(
    protocol: ProxyProtocol,
    onProtocol: (ProxyProtocol) -> Unit,
    host: String,
    onHost: (String) -> Unit,
    port: String,
    onPort: (String) -> Unit,
    username: String,
    onUsername: (String) -> Unit,
    password: String,
    onPassword: (String) -> Unit,
    enabled: Boolean,
) {
    Text(
        text = stringResource(R.string.proxy_protocol),
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.W600),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp),
    )
    PillSegmentedControl(
        options = listOf(
            protocolLabel(ProxyProtocol.HTTP),
            protocolLabel(ProxyProtocol.HTTPS),
            protocolLabel(ProxyProtocol.SOCKS5),
        ),
        selectedIndex = protocol.ordinal,
        onSelect = { onProtocol(ProxyProtocol.entries[it]) },
    )
    Spacer(Modifier.height(10.dp))
    ProxyField(
        label = stringResource(R.string.proxy_host),
        value = host,
        placeholder = stringResource(R.string.proxy_host_hint),
        enabled = enabled,
        onChange = onHost,
    )
    Spacer(Modifier.height(8.dp))
    ProxyField(
        label = stringResource(R.string.proxy_port),
        value = port,
        placeholder = stringResource(R.string.proxy_port_hint),
        keyboardType = KeyboardType.Number,
        enabled = enabled,
        onChange = onPort,
    )
    Spacer(Modifier.height(8.dp))
    ProxyField(
        label = stringResource(R.string.proxy_username),
        value = username,
        placeholder = stringResource(R.string.proxy_username),
        enabled = enabled,
        onChange = onUsername,
    )
    Spacer(Modifier.height(8.dp))
    ProxyField(
        label = stringResource(R.string.proxy_password),
        value = password,
        placeholder = stringResource(R.string.proxy_password),
        isPassword = true,
        enabled = enabled,
        onChange = onPassword,
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = stringResource(R.string.proxy_credentials_hint),
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ProxyField(
    label: String,
    value: String,
    placeholder: String,
    enabled: Boolean,
    keyboardType: KeyboardType = KeyboardType.Text,
    isPassword: Boolean = false,
    onChange: (String) -> Unit,
) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.W600),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp),
    )
    PillTextField(
        value = value,
        onValueChange = onChange,
        placeholder = placeholder,
        enabled = enabled,
        isPassword = isPassword,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = ImeAction.Next,
        ),
        keyboardActions = KeyboardActions.Default,
    )
}

@Composable
internal fun modeLabel(mode: ProxyMode): String = when (mode) {
    ProxyMode.INHERIT -> stringResource(R.string.source_proxy_inherit)
    ProxyMode.DIRECT -> stringResource(R.string.source_proxy_direct)
    ProxyMode.CUSTOM -> stringResource(R.string.source_proxy_custom)
}

@Composable
internal fun modeDetail(mode: ProxyMode): String = when (mode) {
    ProxyMode.INHERIT -> stringResource(R.string.source_proxy_inherit_detail)
    ProxyMode.DIRECT -> stringResource(R.string.source_proxy_direct_detail)
    ProxyMode.CUSTOM -> stringResource(R.string.source_proxy_custom_detail)
}

@Composable
private fun protocolLabel(protocol: ProxyProtocol): String = when (protocol) {
    ProxyProtocol.HTTP -> stringResource(R.string.proxy_protocol_http)
    ProxyProtocol.HTTPS -> stringResource(R.string.proxy_protocol_https)
    ProxyProtocol.SOCKS5 -> stringResource(R.string.proxy_protocol_socks5)
}

@Composable
internal fun validationText(error: ProxyValidationError): String = when (error) {
    ProxyValidationError.HOST_REQUIRED -> stringResource(R.string.proxy_host_required)
    ProxyValidationError.HOST_INVALID -> stringResource(R.string.proxy_invalid_host)
    ProxyValidationError.PORT_REQUIRED -> stringResource(R.string.proxy_port_required)
    ProxyValidationError.PORT_INVALID -> stringResource(R.string.proxy_invalid_port)
}

internal fun Result<Unit>.toStatus(context: android.content.Context): ProxyStatus =
    fold(
        onSuccess = { ProxyStatus(context.getString(R.string.proxy_test_ok), good = true) },
        onFailure = { error ->
            val message = error.message.orEmpty()
            val text = if (message.contains("authentication", ignoreCase = true) ||
                message.contains("407")
            ) {
                context.getString(R.string.proxy_auth_failed)
            } else {
                context.getString(
                    R.string.proxy_test_failed,
                    message.ifBlank { context.getString(R.string.proxy_unavailable) },
                )
            }
            ProxyStatus(text, good = false)
        },
    )

internal fun testTarget(config: SourceConfig): String {
    if (config.baseUrl.isBlank()) return ProxyTester.DEFAULT_TEST_URL
    return if (config.kind == SourceKind.ADDON) {
        AddonClient.manifestUrl(AddonClient.normalizeBase(config.baseUrl))
    } else {
        config.baseUrl
    }
}
