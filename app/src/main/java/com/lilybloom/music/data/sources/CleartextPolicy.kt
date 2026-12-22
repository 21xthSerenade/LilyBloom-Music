package com.lilybloom.music.data.sources

import android.security.NetworkSecurityPolicy
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.data.sources.module.ModuleSandboxPolicy
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Whether LilyBloom Music will send plain HTTP to [url]'s host, for the addresses a person types
 * in themselves: addons, WebDAV, a Resonance server. */
internal fun cleartextPermitted(url: String): Boolean {
    val host = url.trim().toHttpUrlOrNull()?.host ?: return true
    val platform = runCatching { NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted(host) }
        .getOrDefault(true)
    if (!platform) return false
    return BuildConfig.FLAVOR == "dev" || isLocalNetworkHost(host)
}

/** This phone, an address on the local network, or a `.local` (mDNS) name such as `nas.local`,
 * which only ever resolves on the local network. Never a public host, and never link-local. */
internal fun isLocalNetworkHost(host: String): Boolean {
    val h = host.lowercase().trimEnd('.')
    if (h.endsWith(".local") && ModuleSandboxPolicy.ipLiteral(h) == null) return true
    return ModuleSandboxPolicy.isLocalOrPrivateHost(h) && !ModuleSandboxPolicy.isLinkLocal(h)
}
