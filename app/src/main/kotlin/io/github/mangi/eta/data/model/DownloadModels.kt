package io.github.mangi.eta.data.model

/** 下载源清单里的一条：通用源（带 URL 模板）或固定直链。 */
internal data class DownloadSourceEntry(
    val id: String,
    val name: String,
    val kind: String,
    val tags: List<String>,
    val urls: List<String>,
    /** 可套用镜像前缀的原始 URL 模板；为空表示这条不支持镜像加速。 */
    val raw: String? = null,
    val priority: Int = 20,
    /** 探测地址：真实存在的小文件；没有就退回用 urls[0]。 */
    val probe: String = "",
    /** 用户自定义源（来自 workspace/downloads/sources.json）。 */
    val custom: Boolean = false,
)

/** 镜像前缀：把 {raw} 替换成原始 URL。 */
internal data class DownloadMirror(
    val name: String,
    val prefix: String,
    /** 探测地址：真实存在的小文件，用来判断这个镜像还能不能用。 */
    val probe: String = "",
)

/**
 * 下载源目录。
 *
 * 内置清单来自 `assets/download_sources.json`（脚本 `scripts/gen_download_sources.py` 生成），
 * 用户自定义源来自 `workspace/downloads/sources.json`，两者合并后即为可用源集合。
 */
internal data class DownloadSourceCatalog(
    val version: Int = 1,
    val mirrors: List<DownloadMirror> = emptyList(),
    val sources: List<DownloadSourceEntry> = emptyList(),
    val direct: List<DownloadSourceEntry> = emptyList(),
    val custom: List<DownloadSourceEntry> = emptyList(),
) {
    val all: List<DownloadSourceEntry> = sources + direct + custom

    /** 允许下载的域名白名单：内置源、镜像与自定义源里出现过的所有主机名。 */
    fun whitelistDomains(): Set<String> {
        val domains = linkedSetOf<String>()
        all.forEach { entry ->
            entry.urls.forEach { url -> hostOf(url)?.let(domains::add) }
            entry.raw?.let { raw -> hostOf(raw)?.let(domains::add) }
        }
        mirrors.forEach { mirror -> hostOf(mirror.prefix)?.let(domains::add) }
        return domains
    }

    /** 某个域名是否在白名单内。 */
    fun isAllowedHost(host: String): Boolean {
        val target = host.trim().lowercase()
        if (target.isEmpty()) return false
        return whitelistDomains().any { domain ->
            target == domain || target.endsWith(".$domain")
        }
    }

    /** 生成某个 URL 的候选下载地址：原地址 + 可用镜像地址。 */
    fun candidatesFor(url: String): List<String> {
        val result = linkedSetOf<String>()
        result += url
        mirrors.forEach { mirror ->
            if (url.contains("github.com") || url.contains("githubusercontent.com")) {
                result += mirror.prefix.replace("{raw}", url)
            }
        }
        return result.toList()
    }

    /** 按关键字找相关源（给 AI 用名字查找时参考）。 */
    fun search(keyword: String, limit: Int = 8): List<DownloadSourceEntry> {
        val key = keyword.trim().lowercase()
        if (key.isEmpty()) return emptyList()
        return all.asSequence()
            .filter { entry ->
                entry.name.lowercase().contains(key) ||
                    entry.id.lowercase().contains(key) ||
                    entry.tags.any { it.lowercase().contains(key) }
            }
            .sortedBy { it.priority }
            .take(limit)
            .toList()
    }

    companion object {
        private fun hostOf(url: String): String? = runCatching {
            java.net.URI(url).host?.lowercase()?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }
}
