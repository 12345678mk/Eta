package io.github.mangi.eta.agent.tool

import android.content.Context
import io.github.mangi.eta.agent.library.LibraryStore
import io.github.mangi.eta.agent.model.catalog.AgentToolSchema
import io.github.mangi.eta.data.model.LimitCatalog
import io.github.mangi.eta.data.repository.LimitsRepository
import org.json.JSONArray
import org.json.JSONObject

/**
 * 资料库工具：`library_search` 与 `library_read`。
 *
 * 与记忆的区别：记忆是 AI 自己写下的事实，资料库是"要用的材料"——
 * 专家正文、技能文档、你的笔记与文档都在这里，谁都能读，不需要先切换专家。
 */
internal object AgentLibraryToolCatalog {
    const val SEARCH_TOOL_NAME = "library_search"
    const val READ_TOOL_NAME = "library_read"

    val names = setOf(SEARCH_TOOL_NAME, READ_TOOL_NAME)

    fun appendTo(tools: JSONArray) {
        tools.put(searchSchema())
        tools.put(readSchema())
    }

    private fun searchSchema(): JSONObject = AgentToolSchema.function(
        name = SEARCH_TOOL_NAME,
        description = "在资料库里检索资料。资料库聚合了专家正文、技能文档与你的资料，" +
            "任何会话都能读，无需切换专家。返回命中条目的标题、来源、标签与片段。",
        parameters = JSONObject()
            .put("type", "object")
            .put("properties", JSONObject()
                .put(
                    "query",
                    JSONObject()
                        .put("type", "string")
                        .put("minLength", 1)
                        .put("maxLength", 200)
                        .put("description", "检索关键词或问题。"),
                )
                .put(
                    "tags",
                    JSONObject()
                        .put("type", "array")
                        .put("items", JSONObject().put("type", "string").put("maxLength", 40))
                        .put("maxItems", 8)
                        .put("description", "可选：按标签过滤（如 专家、技能、镜像）。"),
                )
                .put(
                    "limit",
                    JSONObject()
                        .put("type", "integer")
                        .put("min", 1)
                        .put("max", 50)
                        .put("description", "最多返回多少条，默认按「限制」页配置。"),
                ))
            .put("required", JSONArray().put("query"))
            .put("additionalProperties", false),
    )

    private fun readSchema(): JSONObject = AgentToolSchema.function(
        name = READ_TOOL_NAME,
        description = "读取资料库里某一条的完整正文。先用 library_search 找到条目 id，再读全文。",
        parameters = JSONObject()
            .put("type", "object")
            .put("properties", JSONObject()
                .put(
                    "entry_id",
                    JSONObject()
                        .put("type", "string")
                        .put("minLength", 1)
                        .put("maxLength", 120)
                        .put("description", "library_search 返回的条目 id。"),
                ))
            .put("required", JSONArray().put("entry_id"))
            .put("additionalProperties", false),
    )
}

/** 资料库工具的执行体。 */
internal class LibraryExecutor(private val context: Context) {

    fun execute(toolName: String, args: JSONObject): String = when (toolName) {
        AgentLibraryToolCatalog.SEARCH_TOOL_NAME -> search(args)
        AgentLibraryToolCatalog.READ_TOOL_NAME -> read(args)
        else -> error("UNKNOWN_LIBRARY_TOOL", "未知的资料库工具：$toolName")
    }

    private fun search(args: JSONObject): String {
        val query = args.optString("query").trim()
        if (query.isEmpty()) return error("LIBRARY_QUERY_REQUIRED", "请提供检索关键词")
        val tags = args.optJSONArray("tags")?.let { array ->
            (0 until array.length()).mapNotNull { array.optString(it)?.trim()?.takeIf(String::isNotEmpty) }
        }.orEmpty()
        val defaultLimit = LimitsRepository.limit(LimitCatalog.LIBRARY_SEARCH_RESULTS)
        val limit = args.optInt("limit", defaultLimit).coerceIn(1, 50)
        val hits = LibraryStore.search(context, query, tags, limit)
        val results = JSONArray()
        hits.forEach { entry ->
            results.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("title", entry.title)
                    .put("source", entry.source)
                    .put("source_id", entry.sourceId)
                    .put("tags", JSONArray(entry.tags))
                    .put("chars", entry.chars)
                    .put("summary", entry.summary.take(300)),
            )
        }
        return JSONObject()
            .put("ok", true)
            .put("query", query)
            .put("count", hits.size)
            .put("results", results)
            .put("hint", "用 library_read 读取具体条目的完整正文")
            .toString()
    }

    private fun read(args: JSONObject): String {
        val id = args.optString("entry_id").trim()
        if (id.isEmpty()) return error("LIBRARY_ENTRY_REQUIRED", "请提供条目 id")
        val entry = LibraryStore.readEntry(context, id)
            ?: return error("LIBRARY_ENTRY_NOT_FOUND", "资料库里没有这个条目：$id")
        val maxChars = LimitsRepository.limit(LimitCatalog.LIBRARY_ENTRY_CHARS)
        val content = entry.content.take(maxChars)
        return JSONObject()
            .put("ok", true)
            .put("id", entry.id)
            .put("title", entry.title)
            .put("source", entry.source)
            .put("tags", JSONArray(entry.tags))
            .put("truncated", entry.content.length > maxChars)
            .put("content", content)
            .toString()
    }

    private fun error(code: String, message: String): String = JSONObject()
        .put("ok", false)
        .put("code", code)
        .put("message", message)
        .toString()
}
