package io.github.mangi.eta.data.model

/**
 * 资料库条目。
 *
 * 一条 = 一个 md 文件（`workspace/library/entries/<id>.md`），
 * frontmatter 记元信息，正文是内容；`index.json` 只存检索用的摘要，避免每次都读全文。
 */
internal data class LibraryEntry(
    val id: String,
    val title: String,
    val summary: String,
    val source: String,
    val sourceId: String,
    val tags: List<String>,
    val chars: Int,
    val updatedAt: Long,
    /** 正文；只有读取时才填充。 */
    val content: String = "",
    /** 永久条目进长期检索；临时条目到期自动清理。 */
    val permanent: Boolean = true,
    /** 临时条目的到期时间（毫秒）；永久条目为 0。 */
    val expiresAt: Long = 0L,
)

/** 资料库索引（`workspace/library/index.json`）。 */
internal data class LibraryIndex(
    val version: Int = 1,
    val entries: List<LibraryEntry> = emptyList(),
) {
    fun find(id: String): LibraryEntry? = entries.firstOrNull { it.id == id }

    /** 关键词检索：标题 > 标签 > 摘要 > 正文（正文需要已加载）。 */
    fun search(
        query: String,
        tags: List<String> = emptyList(),
        limit: Int = 8,
        contentLookup: (String) -> String = { "" },
    ): List<LibraryEntry> {
        val key = query.trim().lowercase()
        val tagFilter = tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        return entries.asSequence()
            .filter { entry ->
                tagFilter.isEmpty() || tagFilter.any { tag -> entry.tags.any { it.lowercase() == tag } }
            }
            .map { entry ->
                val haystack = "${entry.title}\n${entry.tags.joinToString(" ")}\n${entry.summary}".lowercase()
                val score = when {
                    key.isEmpty() -> 1
                    entry.title.lowercase().contains(key) -> 100
                    haystack.contains(key) -> 50
                    contentLookup(entry.id).lowercase().contains(key) -> 20
                    else -> 0
                }
                entry to score
            }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<LibraryEntry, Int>> { it.second }.thenBy { it.first.title })
            .take(limit.coerceIn(1, 50))
            .map { it.first }
            .toList()
    }
}
