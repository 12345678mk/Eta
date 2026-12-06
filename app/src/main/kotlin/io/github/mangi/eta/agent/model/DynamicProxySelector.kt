package io.github.mangi.eta.agent.model

import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.model.NetworkProxyType
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI

/**
 * 动态代理选择器：每次建立连接时读取当前设置，改设置不必重启 App。
 * 未启用或地址无效时返回 NO_PROXY，保证默认行为不变。
 */
internal object DynamicProxySelector : ProxySelector() {

    override fun select(uri: URI?): List<Proxy> {
        val settings = SettingsDataStore.cachedNetworkProxySettings()
        if (!settings.enabled) return listOf(Proxy.NO_PROXY)

        val host = uri?.host?.lowercase().orEmpty()
        if (host.isNotBlank() && bypassMatches(settings.bypass, host)) {
            return listOf(Proxy.NO_PROXY)
        }

        val type = when (settings.type) {
            NetworkProxyType.HTTP -> Proxy.Type.HTTP
            NetworkProxyType.SOCKS -> Proxy.Type.SOCKS
            NetworkProxyType.NONE -> return listOf(Proxy.NO_PROXY)
        }
        return runCatching {
            listOf(Proxy(type, InetSocketAddress(settings.host.trim(), settings.port)))
        }.getOrElse { listOf(Proxy.NO_PROXY) }
    }

    override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) = Unit

    private fun bypassMatches(raw: String, host: String): Boolean {
        if (raw.isBlank()) return false
        return raw.split(',', '，')
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .any { host == it || host.endsWith(".$it") }
    }
}
