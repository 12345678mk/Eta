package io.github.mangi.eta.agent.expert

import androidx.compose.runtime.Immutable

/** 专家定义：人设 + 工具白名单 + 技能绑定。格式与 `experts/` 目录下的 md 的 frontmatter 一致。 */
@Immutable
internal data class Expert(
    val id: String,
    val displayName: String,
    val description: String,
    val category: String = "general",
    val tools: Set<String> = emptySet(),
    val skills: Set<String> = emptySet(),
    val persona: String = "",
    /** single = 单人专家；team = 团长（members 为成员专家 id）。 */
    val type: String = "single",
    val members: List<String> = emptyList(),
    /** 团队预算：0 表示不限制。 */
    val budgetTokens: Int = 0,
    val maxMemberCalls: Int = 0,
    val builtin: Boolean = true,
    val enabled: Boolean = true,
)

internal object ExpertToolMap {

    /** AiMini 工具名 → Eta 工具名；未收录的名字直接丢弃（宁缺勿错）。 */
    private val MAP = mapOf(
        "readFile" to "read_file",
        "readfile" to "read_file",
        "writeFile" to "write_file",
        "editFile" to "edit_file",
        "list" to "list_directory",
        "search" to "grep_files",
        "glob" to "glob_files",
        "Bash" to "terminal",
        "bash" to "terminal",
        "terminal" to "terminal",
        "websearch" to "web_search",
        "webfetch" to "fetch_url",
        "viewImage" to "read_image",
        "sendFile" to "present_to_user",
        "memory" to "memory_get",
        "todo" to "todo_write",
        "task" to "subagent",
        "askUser" to "ask_user",
    )

    fun toEta(names: Collection<String>): Set<String> = names
        .mapNotNull { raw -> MAP[raw.trim()] ?: raw.trim().takeIf { it.contains('_') } }
        .toSet()
}
