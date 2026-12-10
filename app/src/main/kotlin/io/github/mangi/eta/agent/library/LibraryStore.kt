package io.github.mangi.eta.agent.library

import android.content.Context
import io.github.mangi.eta.agent.skill.SkillParser
import io.github.mangi.eta.agent.terminal.TerminalPrivateStorage
import io.github.mangi.eta.data.model.LibraryEntry
import io.github.mangi.eta.data.model.LibraryIndex
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 资料库：把专家正文、技能文档等聚合成一个「比记忆放得更多」的知识库。
 *
 * 布局：
 * - `workspace/library/entries/<id>.md`：一条一个文件（frontmatter + 正文）
 * - `workspace/library/index.json`：检索用索引（标题、摘要、标签、来源）
 *
 * AI 读取方式：自动注入命中段落 + 按需检索（`library_search` / `library_read`）。
 */
internal object LibraryStore {
    private const val DIR = "library"
    private const val ENTRIES = "entries"
    private const val INDEX = "index.json"
    private const val EXPERT_ASSETS = "builtin_experts"
    private const val SKILL_ASSETS = "builtin_skills"

    @Volatile
    private var cachedIndex: LibraryIndex? = null

    @Volatile
    private var cachedIndexStamp: Long = 0L

    fun libraryDir(context: Context): File {
        val root = TerminalPrivateStorage.workspace(context.filesDir)
        val dir = File(root, DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun entriesDir(context: Context): File {
        val dir = File(libraryDir(context), ENTRIES)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun indexFile(context: Context): File = File(libraryDir(context), INDEX)

    fun index(context: Context): LibraryIndex {
        val file = indexFile(context)
        val stamp = runCatching { file.lastModified() }.getOrDefault(0L)
        cachedIndex?.let { if (it.let { _ -> stamp == cachedIndexStamp }) return it }
        val parsed = runCatching {
            val root = JSONObject(file.readText())
            val array = root.optJSONArray("entries") ?: JSONArray()
            val entries = (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("id").trim()
                if (id.isEmpty()) return@mapNotNull null
                LibraryEntry(
                    id = id,
                    title = item.optString("title").trim().ifEmpty { id },
                    summary = item.optString("summary").trim(),
                    source = item.optString("source").trim().ifEmpty { "local" },
                    sourceId = item.optString("sourceId").trim(),
                    tags = item.optJSONArray("tags")?.let { list ->
                        (0 until list.length()).mapNotNull { list.optString(it)?.trim()?.takeIf(String::isNotEmpty) }
                    }.orEmpty(),
                    chars = item.optInt("chars", 0),
                    updatedAt = item.optLong("updatedAt", 0L),
                )
            }
            LibraryIndex(version = root.optInt("version", 1), entries = entries)
        }.getOrDefault(LibraryIndex())
        cachedIndex = parsed
        cachedIndexStamp = stamp
        return parsed
    }

    fun refresh(context: Context) {
        cachedIndex = null
        cachedIndexStamp = 0L
        index(context)
    }

    /** 读取条目正文。 */
    fun readEntry(context: Context, id: String): LibraryEntry? {
        val meta = index(context).find(id) ?: return null
        val file = File(entriesDir(context), "$id.md")
        if (!file.isFile) return null
        val text = runCatching { file.readText() }.getOrNull() ?: return null
        return meta.copy(content = stripFrontmatter(text))
    }

    fun search(
        context: Context,
        query: String,
        tags: List<String> = emptyList(),
        limit: Int = 8,
    ): List<LibraryEntry> = index(context).search(query, tags, limit) { id ->
        readEntry(context, id)?.content.orEmpty()
    }

    /**
     * 取出与当前输入相关的段落，用于自动注入。
     * 只取命中段，不塞全文，避免上下文被资料库撑爆。
     */
    fun relevantExcerpts(
        context: Context,
        query: String,
        budgetChars: Int,
        maxEntries: Int = 6,
    ): String {
        if (budgetChars <= 0) return ""
        val key = query.trim().lowercase()
        if (key.isEmpty()) return ""
        val hits = search(context, query, emptyList(), maxEntries)
        if (hits.isEmpty()) return ""
        val builder = StringBuilder()
        for (entry in hits) {
            val content = readEntry(context, entry.id)?.content ?: continue
            val paragraphs = content.split("\n\n")
            val matched = paragraphs.filter { it.lowercase().contains(key) }
                .ifEmpty { listOf(content.take(600)) }
            for (paragraph in matched) {
                val snippet = "[${entry.title}]\n${paragraph.trim()}"
                if (builder.length + snippet.length > budgetChars) return builder.toString()
                builder.append(snippet).append("\n\n")
            }
        }
        return builder.toString().trim()
    }

    /**
     * 把内置专家与技能迁入资料库（按二级标题切条）。
     *
     * @return 新写入的条目数
     */
    fun seedFromBuiltinSources(context: Context): Int {
        // 已经建过库就不重复写：否则每次启动都会重写全部条目。
        if (runCatching { indexFile(context).isFile }.getOrDefault(false)) {
            return 0
        }
        val entries = mutableListOf<LibraryEntry>()
        readAssetFiles(context, EXPERT_ASSETS) { name, text ->
            val parsed = SkillParser.parseSkillFileFromText(text)
            val front = parsed.frontmatter
            val title = front["displayName"]?.trim().orEmpty().ifEmpty { name }
            val id = "expert-${front["name"]?.trim().orEmpty().ifEmpty { name }}"
            entries += splitIntoEntries(
                id = id,
                title = title,
                source = "expert",
                sourceId = front["name"]?.trim().orEmpty(),
                tags = listOf("专家", "expert") + SkillParser.splitList(front["tools"]).take(6),
                body = parsed.body,
                summary = front["description"]?.trim().orEmpty(),
            )
        }
        readAssetFiles(context, SKILL_ASSETS) { name, text ->
            val parsed = SkillParser.parseSkillFileFromText(text)
            val front = parsed.frontmatter
            val skillId = front["name"]?.trim().orEmpty().ifEmpty { name }
            entries += splitIntoEntries(
                id = "skill-$skillId",
                title = front["description"]?.trim().orEmpty().ifEmpty { skillId },
                source = "skill",
                sourceId = skillId,
                tags = listOf("技能", "skill") + SkillParser.splitList(front["triggers"]).take(6),
                body = parsed.body,
                summary = front["description"]?.trim().orEmpty(),
            )
        }
        var written = 0
        entries.forEach { entry ->
            val file = File(entriesDir(context), "${entry.id}.md")
            runCatching { file.writeText(renderEntry(entry), Charsets.UTF_8) }
                .onSuccess { written += 1 }
        }
        writeIndex(context, entries)
        refresh(context)
        return written
    }

    /** 自定义资料：用户或 AI 提议入库的内容。 */
    fun putEntry(context: Context, entry: LibraryEntry): Boolean {
        val file = File(entriesDir(context), "${entry.id}.md")
        val ok = runCatching { file.writeText(renderEntry(entry), Charsets.UTF_8) }.isSuccess
        if (ok) {
            val current = index(context).entries.filterNot { it.id == entry.id } + entry
            writeIndex(context, current)
            refresh(context)
        }
        return ok
    }

    /** 删除一个条目。 */
    fun removeEntry(context: Context, id: String): Boolean {
        val file = File(entriesDir(context), "$id.md")
        val ok = runCatching { file.delete() }.getOrDefault(false)
        val current = index(context).entries.filterNot { it.id == id }
        writeIndex(context, current)
        refresh(context)
        return ok
    }

    private fun writeIndex(context: Context, entries: List<LibraryEntry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("title", entry.title)
                    .put("summary", entry.summary)
                    .put("source", entry.source)
                    .put("sourceId", entry.sourceId)
                    .put("tags", JSONArray(entry.tags))
                    .put("chars", entry.chars)
                    .put("updatedAt", entry.updatedAt),
            )
        }
        val root = JSONObject().put("version", 1).put("entries", array)
        runCatching { indexFile(context).writeText(root.toString(), Charsets.UTF_8) }
    }

    private fun splitIntoEntries(
        id: String,
        title: String,
        source: String,
        sourceId: String,
        tags: List<String>,
        body: String,
        summary: String,
    ): List<LibraryEntry> {
        val sections = body.split("\n## ")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (sections.size <= 1) {
            val content = body.trim()
            return listOf(
                LibraryEntry(
                    id = id,
                    title = title,
                    summary = summary.ifEmpty { content.take(160) },
                    source = source,
                    sourceId = sourceId,
                    tags = tags,
                    chars = content.length,
                    updatedAt = System.currentTimeMillis(),
                    content = content,
                ),
            )
        }
        return sections.mapIndexed { index, section ->
            val heading = section.substringBefore('\n').trim()
            val content = section.trim()
            LibraryEntry(
                id = "$id-${index + 1}",
                title = "$title · $heading",
                summary = content.take(160),
                source = source,
                sourceId = sourceId,
                tags = tags,
                chars = content.length,
                updatedAt = System.currentTimeMillis(),
                content = content,
            )
        }
    }

    private fun renderEntry(entry: LibraryEntry): String = buildString {
        append("---\n")
        append("id: ").append(entry.id).append('\n')
        append("title: ").append(entry.title.replace('\n', ' ')).append('\n')
        append("source: ").append(entry.source).append('\n')
        append("sourceId: ").append(entry.sourceId).append('\n')
        append("tags: [").append(entry.tags.joinToString(", ")).append("]\n")
        append("updatedAt: ").append(entry.updatedAt).append('\n')
        append("---\n\n")
        append(entry.content.ifBlank { entry.summary })
    }

    private fun stripFrontmatter(text: String): String {
        if (!text.startsWith("---")) return text
        val end = text.indexOf("\n---", 3)
        if (end <= 0) return text
        return text.substring(end + 4).trim()
    }

    private fun readAssetFiles(context: Context, dir: String, onEach: (String, String) -> Unit) {
        val names = runCatching { context.assets.list(dir)?.toList().orEmpty() }.getOrDefault(emptyList())
        names.filter { it.endsWith(".md") }.forEach { name ->
            val text = runCatching {
                context.assets.open("$dir/$name").bufferedReader().use { it.readText() }
            }.getOrNull() ?: return@forEach
            onEach(name.removeSuffix(".md"), text)
        }
        // 技能目录是两级结构
        if (dir == SKILL_ASSETS) {
            names.filter { !it.endsWith(".md") }.forEach { skillDir ->
                val text = runCatching {
                    context.assets.open("$dir/$skillDir/SKILL.md").bufferedReader().use { it.readText() }
                }.getOrNull() ?: return@forEach
                onEach(skillDir, text)
            }
        }
    }
}
