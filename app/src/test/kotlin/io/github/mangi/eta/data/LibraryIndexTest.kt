package io.github.mangi.eta.data

import io.github.mangi.eta.data.model.LibraryEntry
import io.github.mangi.eta.data.model.LibraryIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 资料库检索：标题命中优先、标签过滤生效、空查询不返回噪声。 */
class LibraryIndexTest {

    private fun entry(
        id: String,
        title: String,
        summary: String = "",
        tags: List<String> = emptyList(),
    ) = LibraryEntry(
        id = id,
        title = title,
        summary = summary,
        source = "expert",
        sourceId = id,
        tags = tags,
        chars = 10,
        updatedAt = 0L,
    )

    private val index = LibraryIndex(
        entries = listOf(
            entry("expert-analyst-1", "项目分析员 · 结论", "摸清项目结构", listOf("专家", "分析")),
            entry("skill-dev-god-1", "dev-god · 工作方式", "落地实现", listOf("技能", "开发")),
            entry("expert-reviewer-1", "审查员 · 风险", "按严重度分组", listOf("专家", "审查")),
        ),
    )

    @Test
    fun titleMatchRanksFirst() {
        val hits = index.search("审查员")
        assertEquals("expert-reviewer-1", hits.first().id)
    }

    @Test
    fun tagFilterRestrictsResults() {
        val hits = index.search("", tags = listOf("技能"))
        assertEquals(1, hits.size)
        assertEquals("skill-dev-god-1", hits.first().id)
    }

    @Test
    fun emptyQueryReturnsEverythingWithinLimit() {
        val hits = index.search("", limit = 2)
        assertEquals(2, hits.size)
    }

    @Test
    fun unmatchedQueryReturnsNothing() {
        assertTrue(index.search("完全不相关的词").isEmpty())
    }

    @Test
    fun contentFallbackFindsEntry() {
        val hits = index.search("隐藏内容") { id ->
            if (id == "expert-analyst-1") "这里提到隐藏内容" else ""
        }
        assertEquals(1, hits.size)
        assertEquals("expert-analyst-1", hits.first().id)
    }
}
