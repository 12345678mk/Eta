package io.github.mangi.eta.agent.memory

import io.github.mangi.eta.data.repository.AgentMemorySnapshot
import io.github.mangi.eta.data.model.LimitCatalog
import io.github.mangi.eta.data.repository.LimitsRepository

internal data class AgentMemoryContext(
    val enabled: Boolean,
    val revision: String,
    val byteSize: Int,
    val coreContent: String,
    val coreTruncated: Boolean,
    val headingIndex: String,
    val coreBudgetChars: Int,
    /** 按当前输入挑出的记忆段落全文（最多几条）。 */
    val relevantContent: String = "",
    val relevantTitles: List<String> = emptyList(),
) {
    companion object {
        val DISABLED = AgentMemoryContext(
            enabled = false,
            revision = "",
            byteSize = 0,
            coreContent = "",
            coreTruncated = false,
            headingIndex = "",
            coreBudgetChars = 0,
            relevantContent = "",
            relevantTitles = emptyList(),
        )
    }
}

internal object AgentMemoryContextBuilder {
    fun empty(contextWindow: Int?): AgentMemoryContext = build(
        snapshot = AgentMemorySnapshot(
            content = "",
            revision = EMPTY_SHA256,
            byteSize = 0,
            lineCount = 0,
        ),
        contextWindow = contextWindow,
    )

    fun build(
        snapshot: AgentMemorySnapshot,
        contextWindow: Int?,
        query: String = "",
    ): AgentMemoryContext {
        val coreBudget = coreBudgetChars(contextWindow)
        val core = extractCore(snapshot.content)
        val headings = snapshot.content.lineSequence()
            .filter { line -> HEADING.matches(line.trimEnd()) }
            .joinToString("\n")
            .take(LimitsRepository.limit(LimitCatalog.MEMORY_HEADING_INDEX_CHARS))
        val relevant = selectRelevant(snapshot.content, query, coreBudget / 2)
        return AgentMemoryContext(
            enabled = true,
            revision = snapshot.revision,
            byteSize = snapshot.byteSize,
            coreContent = core.take(coreBudget),
            coreTruncated = core.length > coreBudget,
            headingIndex = headings,
            coreBudgetChars = coreBudget,
            relevantContent = relevant.first,
            relevantTitles = relevant.second,
        )
    }

    fun coreBudgetChars(contextWindow: Int?): Int {
        val resolvedWindow = contextWindow?.takeIf { it > 0 } ?: DEFAULT_CONTEXT_WINDOW
        return (resolvedWindow / CONTEXT_WINDOW_DIVISOR)
            .coerceIn(
                LimitsRepository.limit(LimitCatalog.MEMORY_CORE_MIN_CHARS),
                LimitsRepository.limit(LimitCatalog.MEMORY_CORE_MAX_CHARS),
            )
    }

    private fun extractCore(content: String): String {
        if (content.isEmpty()) return ""
        val lines = content.split('\n')
        val start = lines.indexOfFirst { it.trim() == CORE_HEADING }
        if (start < 0) return ""
        val end = ((start + 1) until lines.size)
            .firstOrNull { index -> lines[index].startsWith("# ") }
            ?: lines.size
        return lines.subList(start, end).joinToString("\n")
    }

    /**
     * 按当前输入给记忆段落打分，取最相关的几条。
     *
     * 打分规则（轻量、无模型调用）：标题命中 ×3，正文命中 ×1；按分数降序，预算封顶。
     */
    private fun selectRelevant(
        content: String,
        query: String,
        budget: Int,
    ): Pair<String, List<String>> {
        if (query.isBlank() || content.isBlank() || budget <= 0) return "" to emptyList()
        val terms = query.lowercase()
            .split(Regex("[\\s,，。.;；:：!！?？\"“”|/\\\\()（）\\[\\]{}]+"))
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinct()
            .take(30)
        if (terms.isEmpty()) return "" to emptyList()

        data class Section(val title: String, val body: String, var score: Int = 0)

        val sections = mutableListOf<Section>()
        var title = ""
        val body = StringBuilder()
        fun flush() {
            if (title.isBlank() && body.isBlank()) return
            sections += Section(title = title.ifBlank { "（无标题）" }, body = body.toString().trim())
            body.clear()
        }
        content.lineSequence().forEach { line ->
            val trimmed = line.trimEnd()
            if (trimmed.startsWith("# ") || trimmed.startsWith("## ")) {
                flush()
                title = trimmed.removePrefix("## ").removePrefix("# ").trim()
            } else {
                body.appendLine(trimmed)
            }
        }
        flush()

        val filtered = sections.filter { it.title != "核心记忆" }
        filtered.forEach { section ->
            val titleLower = section.title.lowercase()
            val bodyLower = section.body.lowercase()
            var score = 0
            terms.forEach { term ->
                if (titleLower.contains(term)) score += 3
                if (bodyLower.contains(term)) score += 1
            }
            section.score = score
        }

        val picked = filtered.filter { it.score > 0 }
            .sortedWith(compareByDescending<Section> { it.score }.thenBy { it.title })
        if (picked.isEmpty()) return "" to emptyList()

        val builder = StringBuilder()
        val titles = mutableListOf<String>()
        for (section in picked) {
            if (builder.length >= budget) break
            val piece = "## " + section.title + "\n" + section.body + "\n\n"
            if (builder.length + piece.length > budget && builder.isNotEmpty()) break
            builder.append(piece)
            titles += section.title
            if (titles.size >= 5) break
        }
        return builder.toString().trim() to titles
    }

    private val HEADING = Regex("^#{1,2}\\s+.+$")
    private const val CORE_HEADING = "# 核心记忆"
    /** 窗口未知时用于按比例分配记忆、世界书等注入预算的保守基准，不参与压缩判定。 */
    const val DEFAULT_CONTEXT_WINDOW = 128_000
    private const val CONTEXT_WINDOW_DIVISOR = 16
    private const val EMPTY_SHA256 =
        "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
}
