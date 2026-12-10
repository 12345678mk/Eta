package io.github.mangi.eta.agent.model.provider

import io.github.mangi.eta.agent.model.DynamicProxySelector
import io.github.mangi.eta.data.model.LimitCatalog
import io.github.mangi.eta.data.repository.LimitsRepository
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * 模块全局 OkHttp 客户端。
 *
 * 模型流与普通 HTTP 请求共享连接池，但独立设置读取等待与重试策略。
 */
internal object AgentHttpClient {

    private const val WRITE_TIMEOUT_MS = 30_000L

    const val MODEL_READ_TIMEOUT_MS = 300_000L

    private fun modelReadTimeoutMs(): Long =
        LimitsRepository.limit(LimitCatalog.MODEL_READ_TIMEOUT_SEC) * 1_000L

    private fun httpReadTimeoutMs(): Long =
        LimitsRepository.limit(LimitCatalog.HTTP_READ_TIMEOUT_SEC) * 1_000L

    private fun connectTimeoutMs(): Long =
        LimitsRepository.limit(LimitCatalog.MODEL_CONNECT_TIMEOUT_SEC) * 1_000L

    val modelClient: OkHttpClient by lazy {
        client.newBuilder()
            .readTimeout(modelReadTimeoutMs(), TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    private val compactionClient: OkHttpClient by lazy {
        modelClient.newBuilder()
            .callTimeout(modelReadTimeoutMs(), TimeUnit.MILLISECONDS)
            .build()
    }

    fun modelClient(purpose: ProviderRequestPurpose): OkHttpClient =
        if (purpose == ProviderRequestPurpose.COMPACTION) compactionClient else modelClient

    fun vertexClient(client: OkHttpClient): OkHttpClient = client.newBuilder()
        .followRedirects(false)
        .build()

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .proxySelector(DynamicProxySelector)
            .connectTimeout(connectTimeoutMs(), TimeUnit.MILLISECONDS)
            .readTimeout(httpReadTimeoutMs(), TimeUnit.MILLISECONDS)
            .writeTimeout(WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
    }
}
