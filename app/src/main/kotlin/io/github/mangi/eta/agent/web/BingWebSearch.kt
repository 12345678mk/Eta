package io.github.mangi.eta.agent.web

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup

/**
 * 必应国内版搜索：抓 `cn.bing.com/search` 的 HTML 结果，无需 API Key。
 *
 * 只做「链接发现」：返回标题、URL 与摘要；正文仍由 fetch_url 读取。
 */
internal object BingWebSearch {

    const val PROVIDER = "bing_html"
    private const val ENDPOINT = "https://cn.bing.com/search"
    private const val MAX_QUERY_CHARS = 2_000
    private const val MAX_TITLE_CHARS = 512
    private const val MAX_SNIPPET_CHARS = 1_200

    fun searchUrl(query: String, maxResults: Int): String {
        require(query.isNotBlank() && query.length <= MAX_QUERY_CHARS) {
            "query 必须为 1 到 2000 个字符的有效文本"
        }
        val url = requireNotNull(ENDPOINT.toHttpUrlOrNull()).newBuilder()
            .addQueryParameter("q", query.trim())
            .addQueryParameter("count", maxResults.coerceIn(1, 10).toString())
            .addQueryParameter("setlang", "zh-CN")
            .build()
        return url.toString()
    }

    fun parse(
        html: String,
        finalUrl: String,
        maxResults: Int,
        ensureActive: () -> Unit = {},
    ): SearchPage {
        ensureActive()
        val document = Jsoup.parse(html, finalUrl)
        if (document.selectFirst("form#b_captcha, .b_captcha, #challenge-form, .anomaly-modal__modal, .anomaly-modal__puzzle") != null) {
            throw WebSearchException("SEARCH_CHALLENGE", "必应要求人机验证，请稍后重试或换搜索后端")
        }
        val blocks = document.select("li.b_algo")
        val results = mutableListOf<SearchResult>()
        val seen = hashSetOf<String>()
        for (block in blocks) {
            ensureActive()
            if (results.size >= maxResults) break
            val anchor = block.selectFirst("h2 a[href]") ?: continue
            val href = anchor.absUrl("href").ifBlank { anchor.attr("href") }
            if (href.isBlank() || !href.startsWith("http") || !seen.add(href)) continue
            val title = anchor.text().trim().take(MAX_TITLE_CHARS).ifBlank { href }
            val snippet = (
                block.selectFirst(".b_caption p")?.text()
                    ?: block.selectFirst("p")?.text()
                    ?: ""
                ).trim().take(MAX_SNIPPET_CHARS)
            results += SearchResult(title = title, url = href, snippet = snippet)
        }
        if (results.isEmpty()) {
            throw WebSearchException("SEARCH_PARSE_FAILED", "必应未返回可解析结果，可能页面结构变化或请求被拦截")
        }
        return SearchPage(
            provider = PROVIDER,
            searchUrl = finalUrl,
            results = results,
            limited = results.size >= maxResults,
        )
    }
}
