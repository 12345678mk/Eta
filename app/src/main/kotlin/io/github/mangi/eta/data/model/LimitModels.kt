package io.github.mangi.eta.data.model

/**
 * 限额定义：所有"有明确上限"的项都在这里登记。
 *
 * 规则：
 * - `defaultValue` 必须等于改造前的硬编码值，保证不改配置时行为完全一致；
 * - `minValue` / `maxValue` 是**固定的安全范围**，用户只能改值，改不了范围；
 * - 分组用于设置页展示，`group` 为空表示尚未开放（对应批次未落地）。
 */
internal data class LimitDefinition(
    val key: String,
    val title: String,
    val summary: String,
    val group: String,
    val defaultValue: Int,
    val minValue: Int,
    val maxValue: Int,
    val unit: String = "",
) {
    fun clamp(value: Int): Int = value.coerceIn(minValue, maxValue)
}

internal object LimitCatalog {

    const val GROUP_MEMORY = "上下文与记忆"
    const val GROUP_SUBAGENT = "子代理"
    const val GROUP_TERMINAL = "终端"
    const val GROUP_MODEL = "模型请求"
    const val GROUP_WEB = "搜索与抓取"
    const val GROUP_LIBRARY = "资料库"
    const val GROUP_ROOM = "会议室"
    const val GROUP_DOWNLOAD = "下载"

    // —— 上下文与记忆 ——
    const val MEMORY_CORE_MIN_CHARS = "memory.core.minChars"
    const val MEMORY_CORE_MAX_CHARS = "memory.core.maxChars"
    const val MEMORY_HEADING_INDEX_CHARS = "memory.headingIndexChars"

    // —— 子代理 ——
    const val SUBAGENT_OUTPUT_CHARS = "subagent.outputChars"
    const val SUBAGENT_SNAPSHOT_PROMPT_CHARS = "subagent.snapshotPromptChars"
    const val SUBAGENT_MAX_STEPS = "subagent.maxSteps"

    // —— 终端 ——
    const val TERMINAL_OUTPUT_CHARS = "terminal.outputChars"

    // —— 模型请求 ——
    const val MODEL_READ_TIMEOUT_SEC = "model.readTimeoutSec"
    const val MODEL_CONNECT_TIMEOUT_SEC = "model.connectTimeoutSec"
    const val HTTP_READ_TIMEOUT_SEC = "http.readTimeoutSec"

    // —— 搜索与抓取 ——
    const val WEB_SEARCH_QUERY_CHARS = "web.search.queryChars"
    const val WEB_SEARCH_TITLE_CHARS = "web.search.titleChars"
    const val WEB_SEARCH_SNIPPET_CHARS = "web.search.snippetChars"
    const val WEB_SEARCH_RESULT_CHARS = "web.search.resultChars"
    const val WEB_PAGE_MAX_CHARS = "web.page.maxChars"
    const val WEB_PAGE_OUTPUT_CHARS = "web.page.outputChars"
    const val WEB_PAGE_MAX_LINKS = "web.page.maxLinks"

    // —— 资料库 ——
    const val LIBRARY_INJECTION_CHARS = "library.injectionChars"
    const val LIBRARY_SEARCH_RESULTS = "library.searchResults"
    const val LIBRARY_ENTRY_CHARS = "library.entryChars"
    const val LIBRARY_MAX_ENTRIES = "library.maxEntries"

    // —— 会议室 ——
    const val ROOM_MAX_MEMBERS = "room.maxMembers"
    const val ROOM_MAX_CALLS = "room.maxCalls"
    const val ROOM_MAX_TOKENS = "room.maxTokens"
    const val ROOM_PARALLEL = "room.parallel"
    const val ROOM_PROPOSAL_QUEUE = "room.proposalQueue"

    // —— 下载 ——
    const val DOWNLOAD_MAX_BYTES = "download.maxBytes"
    const val DOWNLOAD_TIMEOUT_SEC = "download.timeoutSec"
    const val DOWNLOAD_SOURCE_COOLDOWN_HOURS = "download.sourceCooldownHours"
    const val DOWNLOAD_MAX_FILES = "download.maxFiles"

    val ALL: List<LimitDefinition> = listOf(
        LimitDefinition(
            MEMORY_CORE_MIN_CHARS, "记忆核心最小注入", "记忆核心注入的最少字符数",
            GROUP_MEMORY, 4_000, 1_000, 32_000, "字",
        ),
        LimitDefinition(
            MEMORY_CORE_MAX_CHARS, "记忆核心最大注入", "记忆核心注入的最多字符数",
            GROUP_MEMORY, 32_000, 4_000, 200_000, "字",
        ),
        LimitDefinition(
            MEMORY_HEADING_INDEX_CHARS, "记忆标题索引长度", "记忆标题索引最多保留多少字符",
            GROUP_MEMORY, 4_000, 500, 40_000, "字",
        ),
        LimitDefinition(
            SUBAGENT_OUTPUT_CHARS, "子代理最终输出长度", "子代理返回给主 Agent 的正文上限",
            GROUP_SUBAGENT, 12_000, 1_000, 200_000, "字",
        ),
        LimitDefinition(
            SUBAGENT_SNAPSHOT_PROMPT_CHARS, "子代理快照提示长度", "时间线快照里记录的子代理提示长度",
            GROUP_SUBAGENT, 4_000, 500, 40_000, "字",
        ),
        LimitDefinition(
            SUBAGENT_MAX_STEPS, "子代理最大步骤数", "单个子代理最多记录多少步工具调用",
            GROUP_SUBAGENT, 48, 8, 500, "步",
        ),
        LimitDefinition(
            TERMINAL_OUTPUT_CHARS, "终端输出长度", "终端单次返回的输出上限",
            GROUP_TERMINAL, 16_000, 1_000, 500_000, "字",
        ),
        LimitDefinition(
            MODEL_READ_TIMEOUT_SEC, "模型读取超时", "模型流式响应的读取超时",
            GROUP_MODEL, 300, 30, 3_600, "秒",
        ),
        LimitDefinition(
            MODEL_CONNECT_TIMEOUT_SEC, "模型连接超时", "建立模型连接的等待上限",
            GROUP_MODEL, 15, 5, 300, "秒",
        ),
        LimitDefinition(
            HTTP_READ_TIMEOUT_SEC, "普通请求读超时", "搜索、抓取等普通 HTTP 请求的读取超时",
            GROUP_MODEL, 60, 5, 600, "秒",
        ),
        LimitDefinition(
            WEB_SEARCH_QUERY_CHARS, "搜索词长度", "单次搜索关键词的最大长度",
            GROUP_WEB, 2_000, 100, 20_000, "字",
        ),
        LimitDefinition(
            WEB_SEARCH_TITLE_CHARS, "搜索结果标题长度", "单条搜索结果标题的最大长度",
            GROUP_WEB, 512, 50, 4_000, "字",
        ),
        LimitDefinition(
            WEB_SEARCH_SNIPPET_CHARS, "搜索摘要长度", "单条搜索结果摘要的最大长度",
            GROUP_WEB, 1_200, 100, 10_000, "字",
        ),
        LimitDefinition(
            WEB_SEARCH_RESULT_CHARS, "搜索结果总长度", "一次搜索全部结果的最大长度",
            GROUP_WEB, 24_000, 1_000, 400_000, "字",
        ),
        LimitDefinition(
            WEB_PAGE_MAX_CHARS, "网页正文长度", "抓取网页正文的保留上限",
            GROUP_WEB, 200_000, 1_000, 2_000_000, "字",
        ),
        LimitDefinition(
            WEB_PAGE_OUTPUT_CHARS, "单页返回长度", "单次分页返回的正文上限",
            GROUP_WEB, 16_000, 500, 200_000, "字",
        ),
        LimitDefinition(
            WEB_PAGE_MAX_LINKS, "网页链接数量", "抓取网页时最多保留多少链接",
            GROUP_WEB, 200, 10, 2_000, "个",
        ),
        LimitDefinition(
            LIBRARY_INJECTION_CHARS, "资料库注入长度", "每轮自动注入资料库内容的字符上限",
            GROUP_LIBRARY, 12_000, 500, 200_000, "字",
        ),
        LimitDefinition(
            LIBRARY_SEARCH_RESULTS, "资料库检索条数", "一次检索最多返回多少条",
            GROUP_LIBRARY, 8, 1, 50, "条",
        ),
        LimitDefinition(
            LIBRARY_ENTRY_CHARS, "资料条目读取长度", "读取单条资料正文的字符上限",
            GROUP_LIBRARY, 60_000, 500, 500_000, "字",
        ),
        LimitDefinition(
            LIBRARY_MAX_ENTRIES, "资料库条目上限", "资料库最多容纳多少条目",
            GROUP_LIBRARY, 2_000, 10, 100_000, "条",
        ),
        LimitDefinition(
            ROOM_MAX_MEMBERS, "会议室成员上限", "单个会议室最多多少名成员",
            GROUP_ROOM, 8, 1, 32, "人",
        ),
        LimitDefinition(
            ROOM_MAX_CALLS, "会议室调用上限", "单场会议最多派发多少次成员调用",
            GROUP_ROOM, 12, 1, 200, "次",
        ),
        LimitDefinition(
            ROOM_MAX_TOKENS, "会议室 token 上限", "单场会议允许消耗的 token 上限",
            GROUP_ROOM, 200_000, 1_000, 20_000_000, "token",
        ),
        LimitDefinition(
            ROOM_PARALLEL, "会议室并发上限", "同时在跑的成员数上限",
            GROUP_ROOM, 4, 1, 16, "人",
        ),
        LimitDefinition(
            ROOM_PROPOSAL_QUEUE, "待批准队列上限", "待批准提议最多保留多少条",
            GROUP_ROOM, 50, 1, 500, "条",
        ),
        LimitDefinition(
            DOWNLOAD_MAX_BYTES, "单次下载上限", "download 工具单次允许下载的最大体积",
            GROUP_DOWNLOAD, 209_715_200, 1_048_576, 2_000_000_000, "字节",
        ),
        LimitDefinition(
            DOWNLOAD_TIMEOUT_SEC, "下载超时", "单次下载的超时时间",
            GROUP_DOWNLOAD, 600, 10, 7_200, "秒",
        ),
        LimitDefinition(
            DOWNLOAD_SOURCE_COOLDOWN_HOURS, "失效源冷却时长", "下载失败的源多久内不再尝试",
            GROUP_DOWNLOAD, 24, 1, 720, "小时",
        ),
        LimitDefinition(
            DOWNLOAD_MAX_FILES, "清理扫描文件上限", "收尾清理最多扫描多少个文件",
            GROUP_DOWNLOAD, 500, 10, 100_000, "个",
        ),
    )

    fun find(key: String): LimitDefinition? = ALL.firstOrNull { it.key == key }

    /**
     * 已登记但对应功能尚未落地的项：先展示出来（让用户知道将来能调），
     * 但不允许修改，避免“改了没反应”的假象。
     */
    val PENDING_KEYS: Set<String> = setOf(
        WEB_SEARCH_QUERY_CHARS, WEB_SEARCH_TITLE_CHARS, WEB_SEARCH_SNIPPET_CHARS, WEB_SEARCH_RESULT_CHARS,
        LIBRARY_INJECTION_CHARS, LIBRARY_SEARCH_RESULTS, LIBRARY_ENTRY_CHARS, LIBRARY_MAX_ENTRIES,
        ROOM_MAX_MEMBERS, ROOM_MAX_CALLS, ROOM_MAX_TOKENS, ROOM_PARALLEL, ROOM_PROPOSAL_QUEUE,
        DOWNLOAD_MAX_BYTES, DOWNLOAD_TIMEOUT_SEC, DOWNLOAD_SOURCE_COOLDOWN_HOURS, DOWNLOAD_MAX_FILES,
    )

    fun isActive(key: String): Boolean = key !in PENDING_KEYS

    fun groups(): List<String> = ALL.map { it.group }.distinct()

    fun inGroup(group: String): List<LimitDefinition> = ALL.filter { it.group == group }
}
