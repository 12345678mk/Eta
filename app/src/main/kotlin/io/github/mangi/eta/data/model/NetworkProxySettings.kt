package io.github.mangi.eta.data.model

import kotlinx.serialization.Serializable

@Serializable
internal enum class NetworkProxyType {
    NONE,
    HTTP,
    SOCKS,
}

/**
 * 全局网络代理：同时作用于模型请求、网页搜索/抓取与下载。
 * 修改后下一次请求生效（DynamicProxySelector 每次取连接时读取最新值）。
 */
@Serializable
internal data class NetworkProxySettings(
    val type: NetworkProxyType = NetworkProxyType.NONE,
    val host: String = "",
    val port: Int = 0,
    /** 不走代理的域名后缀，逗号分隔。 */
    val bypass: String = "",
) {
    val enabled: Boolean
        get() = type != NetworkProxyType.NONE && host.isNotBlank() && port in 1..65535
}
