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

internal data class ProxyStatus(val message: String, val good: Boolean)

internal data class GlobalProxyDraft(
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

internal data class SourceProxyDraft(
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
