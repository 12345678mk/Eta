package io.github.mangi.eta.data.model

import kotlinx.serialization.Serializable

@Serializable
internal enum class WebToolBackend {
    /** 内置网页正文解析（fetch_url 用），不依赖任何外部服务。 */
    BUILTIN,
    SEARXNG,
    BRAVE,
    SERPER,
    TAVILY,
    DEEPSEEK,
    CUSTOM,
}

@Serializable
internal enum class WebHttpMethod {
    POST,
    GET,
}

@Serializable
internal data class DeepSeekWebConfig(
    val baseUrl: String = DEFAULT_BASE_URL,
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://api.deepseek.com"
    }
}

@Serializable
internal data class SearxngConfig(
    /** 实例根地址，如 https://searx.example.com（自动补 /search）。 */
    val url: String = "",
    val language: String = "zh-CN",
)

@Serializable
internal data class CustomWebSearchConfig(
    val method: WebHttpMethod = WebHttpMethod.POST,
    val url: String = "",
    val headersText: String = "",
    val bodyTemplate: String = DEFAULT_BODY_TEMPLATE,
    val resultsPath: String = DEFAULT_RESULTS_PATH,
    val titleField: String = DEFAULT_TITLE_FIELD,
    val urlField: String = DEFAULT_URL_FIELD,
    val snippetField: String = DEFAULT_SNIPPET_FIELD,
) {
    companion object {
        const val DEFAULT_BODY_TEMPLATE = """{"query": {{query_json}}, "count": {{count}}}"""
        const val DEFAULT_RESULTS_PATH = "results"
        const val DEFAULT_TITLE_FIELD = "title"
        const val DEFAULT_URL_FIELD = "url"
        const val DEFAULT_SNIPPET_FIELD = "snippet"
    }
}

@Serializable
internal data class CustomWebFetchConfig(
    val method: WebHttpMethod = WebHttpMethod.POST,
    val url: String = "",
    val headersText: String = "",
    val bodyTemplate: String = DEFAULT_BODY_TEMPLATE,
    val contentField: String = DEFAULT_CONTENT_FIELD,
    val titleField: String = DEFAULT_TITLE_FIELD,
) {
    companion object {
        const val DEFAULT_BODY_TEMPLATE = """{"url": {{url_json}}}"""
        const val DEFAULT_CONTENT_FIELD = "content"
        const val DEFAULT_TITLE_FIELD = "title"
    }
}

@Serializable
internal data class WebToolsSettings(
    /** 搜索后端：不再内置免 key 的聚合源，必须用户自配（SearXNG / Brave / Serper / Tavily / DeepSeek / 自定义）。 */
    val searchBackend: WebToolBackend = WebToolBackend.SEARXNG,
    val fetchBackend: WebToolBackend = WebToolBackend.BUILTIN,
    val deepSeek: DeepSeekWebConfig = DeepSeekWebConfig(),
    val customSearch: CustomWebSearchConfig = CustomWebSearchConfig(),
    val customFetch: CustomWebFetchConfig = CustomWebFetchConfig(),
    val searxng: SearxngConfig = SearxngConfig(),
) {
    /**
     * 是否存在一个**已配置可用**的搜索后端。
     *
     * 一个都没配时，`web_search` 工具不会暴露给模型——宁可没有搜索，也不用垃圾结果糊弄。
     */
    fun hasUsableSearchBackend(credentials: WebToolsCredentials = WebToolsCredentials()): Boolean = when (searchBackend) {
        WebToolBackend.SEARXNG -> searxng.url.isNotBlank()
        WebToolBackend.BRAVE -> credentials.braveApiKey.isNotBlank()
        WebToolBackend.SERPER -> credentials.serperApiKey.isNotBlank()
        WebToolBackend.TAVILY -> credentials.tavilyApiKey.isNotBlank()
        WebToolBackend.DEEPSEEK -> credentials.deepSeekApiKey.isNotBlank()
        WebToolBackend.CUSTOM -> customSearch.url.isNotBlank()
        WebToolBackend.BUILTIN -> false
    }
}

@Serializable
internal data class WebToolsCredentials(
    val deepSeekApiKey: String = "",
    val customSearchApiKey: String = "",
    val customFetchApiKey: String = "",
    val searxngApiKey: String = "",
    val braveApiKey: String = "",
    val serperApiKey: String = "",
    val tavilyApiKey: String = "",
)
