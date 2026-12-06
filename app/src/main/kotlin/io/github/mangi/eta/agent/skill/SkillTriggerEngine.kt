package io.github.mangi.eta.agent.skill

import androidx.compose.runtime.Immutable
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 技能触发引擎：根据本轮用户输入与近期上下文，挑选需要「直灌正文」的技能。
 *
 * 设计目标：
 * 1. 解决「模型只看索引、不读正文」导致的技能漏用；
 * 2. 控制上下文预算：默认最多直灌 2 个技能、正文合计不超过 [DEFAULT_BUDGET_CHARS] 字符；
 * 3. 支持反向触发词（anti-triggers），避免技能误伤无关任务；
 * 4. 读取失败、无触发词、正文超预算时降级为「仅提及」，不影响主流程。
 *
 * frontmatter 约定（写在 SKILL.md 顶部，均为可选）：
 * ```
 * triggers: 崩溃, 报错, 闪退
 * anti-triggers: 写文案, 闲聊
 * mode: hard | soft | mention
 * priority: 1-9
 * stage: once | every
 * ```
 */
object SkillTriggerEngine {

    const val DEFAULT_MAX_FULL_INJECTS = 2
    const val DEFAULT_BUDGET_CHARS = 12_000
    private const val MIN_SCORE = 1
    private const val MAX_MENTIONS = 6
    private const val CACHE_LIMIT = 64

    enum class Mode { HARD, SOFT, MENTION }

    @Immutable
    data class Injection(
        val skillId: String,
        val name: String,
        val mode: Mode,
        val matchedTriggers: List<String>,
        val body: String,
    )

    @Immutable
    data class Mention(
        val skillId: String,
        val name: String,
        val description: String,
        val matchedTriggers: List<String>,
    )

    data class Selection(
        val injections: List<Injection> = emptyList(),
        val mentions: List<Mention> = emptyList(),
        val skipped: List<Pair<String, String>> = emptyList(),
    ) {
        val isEmpty: Boolean get() = injections.isEmpty() && mentions.isEmpty()

        fun summary(): String = buildString {
            append("inject=").append(injections.size)
            append(", mention=").append(mentions.size)
            if (injections.isNotEmpty()) {
                append(" [")
                append(injections.joinToString(",") { "${it.skillId}:${it.mode.name.lowercase()}" })
                append("]")
            }
            if (skipped.isNotEmpty()) {
                append(", skip=").append(skipped.size)
            }
        }
    }

    private data class Rules(
        val triggers: List<String>,
        val antiTriggers: List<String>,
        val mode: Mode,
        val priority: Int,
    )

    private data class CacheEntry(val mtime: Long, val size: Long, val rules: Rules?)

    private val rulesCache = ConcurrentHashMap<String, CacheEntry>()

    /**
     * 从本轮输入与近期上下文中挑选技能。
     *
     * @param userPrompt 本轮用户输入
     * @param recentContext 近期对话摘要文本（可为空）
     * @param skills 当前可用技能
     * @param loadBody 读取技能正文；返回 null 视为读取失败，降级为提及
     */
    fun select(
        userPrompt: String,
        recentContext: String,
        skills: List<SkillIndexEntry>,
        loadBody: (SkillIndexEntry) -> ResolvedSkillContext?,
        maxFullInjects: Int = DEFAULT_MAX_FULL_INJECTS,
        budgetChars: Int = DEFAULT_BUDGET_CHARS,
    ): Selection {
        if (skills.isEmpty()) return Selection()
        if (userPrompt.isBlank() && recentContext.isBlank()) return Selection()
        val haystack = buildString {
            append(userPrompt.lowercase())
            if (recentContext.isNotBlank()) {
                append('\n')
                append(recentContext.lowercase())
            }
        }

        data class Scored(val entry: SkillIndexEntry, val rules: Rules, val score: Int, val hits: List<String>)

        val scored = skills.mapNotNull { entry ->
            val rules = rulesOf(entry) ?: return@mapNotNull null
            if (rules.triggers.isEmpty()) return@mapNotNull null
            val hits = rules.triggers.filter { it.isNotBlank() && haystack.contains(it.lowercase()) }
            if (hits.isEmpty()) return@mapNotNull null
            var score = hits.size * 2 + hits.count { it.length >= 3 }
            val antiHits = rules.antiTriggers.count { it.isNotBlank() && haystack.contains(it.lowercase()) }
            score -= antiHits * 3
            Scored(entry, rules, score, hits)
        }.filter { it.score >= MIN_SCORE }
            .sortedWith(
                compareByDescending<Scored> { it.score }
                    .thenByDescending { it.rules.priority }
                    .thenBy { it.entry.id }
            )

        if (scored.isEmpty()) return Selection()

        val injections = mutableListOf<Injection>()
        val mentions = mutableListOf<Mention>()
        val skipped = mutableListOf<Pair<String, String>>()
        var remaining = budgetChars

        for (item in scored) {
            val mode = item.rules.mode
            if (mode == Mode.MENTION) {
                if (mentions.size < MAX_MENTIONS) {
                    mentions += Mention(item.entry.id, item.entry.name, item.entry.description, item.hits)
                }
                continue
            }
            if (injections.size >= maxFullInjects) {
                if (mentions.size < MAX_MENTIONS) {
                    mentions += Mention(item.entry.id, item.entry.name, item.entry.description, item.hits)
                }
                continue
            }
            val body = runCatching { loadBody(item.entry)?.bodyMarkdown }.getOrNull()
            if (body.isNullOrBlank()) {
                skipped += item.entry.id to "body_unavailable"
                if (mentions.size < MAX_MENTIONS) {
                    mentions += Mention(item.entry.id, item.entry.name, item.entry.description, item.hits)
                }
                continue
            }
            if (body.length > remaining) {
                skipped += item.entry.id to "budget"
                if (mentions.size < MAX_MENTIONS) {
                    mentions += Mention(item.entry.id, item.entry.name, item.entry.description, item.hits)
                }
                continue
            }
            remaining -= body.length
            injections += Injection(
                skillId = item.entry.id,
                name = item.entry.name,
                mode = mode,
                matchedTriggers = item.hits,
                body = body,
            )
        }

        return Selection(injections = injections, mentions = mentions, skipped = skipped)
    }

    /** 读取技能 frontmatter 规则，按文件 mtime/size 缓存。 */
    private fun rulesOf(entry: SkillIndexEntry): Rules? {
        val file = File(entry.skillFilePath)
        val mtime = file.lastModified()
        val size = file.length()
        if (mtime <= 0L || size <= 0L) return null
        rulesCache[entry.skillFilePath]?.let { cached ->
            if (cached.mtime == mtime && cached.size == size) return cached.rules
        }
        val parsed = SkillParser.parseSkillFile(file) ?: return null
        val rules = Rules(
            triggers = splitList(parsed.frontmatter["triggers"]),
            antiTriggers = splitList(parsed.frontmatter["anti-triggers"] ?: parsed.frontmatter["anti_triggers"]),
            mode = parseMode(parsed.frontmatter["mode"]),
            priority = parsed.frontmatter["priority"]?.trim()?.toIntOrNull() ?: 0,
        )
        if (rulesCache.size >= CACHE_LIMIT) rulesCache.clear()
        rulesCache[entry.skillFilePath] = CacheEntry(mtime, size, rules)
        return rules
    }

    /** 支持 `a, b, c` 与 `[a, b, c]` 两种写法。 */
    internal fun splitList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val trimmed = raw.trim().removePrefix("[").removeSuffix("]")
        if (trimmed.isBlank()) return emptyList()
        return trimmed.split(',', '，', ';', '；')
            .map { it.trim().trim('"', '\'') }
            .filter { it.isNotBlank() }
            .distinct()
    }

    private fun parseMode(raw: String?): Mode = when (raw?.trim()?.lowercase()) {
        "hard", "force", "always" -> Mode.HARD
        "mention", "index", "hint" -> Mode.MENTION
        else -> Mode.SOFT
    }
}
