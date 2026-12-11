package io.github.mangi.eta.agent.meeting

import java.util.concurrent.ConcurrentHashMap

/**
 * 会议写入归属登记：谁在这一阶段声明了哪些路径前缀。
 *
 * 两条规则：
 * 1. **同一阶段、两个成员声明的范围重叠** → 后派的那个直接被拒（`WRITE_SCOPE_CONFLICT`），
 *    避免两个成员同时改同一个文件；
 * 2. 成员写文件时，路径必须落在自己声明的范围内 → 否则拒绝（`WRITE_SCOPE_VIOLATION`）。
 *
 * 按会话隔离，会话结束即失效。
 */
internal object MeetingScopeRegistry {
    /** conversationKey → stage → member → scopes */
    private val registry = ConcurrentHashMap<String, MutableMap<String, MutableMap<String, List<String>>>>()

    /**
     * 登记一个成员的写入范围。
     *
     * @return 冲突描述；null 表示登记成功。
     */
    fun register(
        conversationKey: String,
        stage: String,
        member: String,
        scopes: List<String>,
    ): String? {
        val normalized = scopes.map { it.trim().trim('/') }.filter { it.isNotEmpty() }
        if (normalized.isEmpty()) return null
        val stages = registry.getOrPut(conversationKey) { ConcurrentHashMap() }
        val members = stages.getOrPut(stage) { ConcurrentHashMap() }
        synchronized(members) {
            members[member] = normalized
            members.forEach { (other, otherScopes) ->
                if (other == member) return@forEach
                val overlap = normalized.firstOrNull { left ->
                    otherScopes.any { right -> overlaps(left, right) }
                }
                if (overlap != null) {
                    return "写入归属冲突：$member 与 $other 在阶段 $stage 声明的范围重叠（$overlap）。" +
                        "并行成员不得写同一片区域，请拆分范围或改为串行阶段。"
                }
            }
        }
        return null
    }

    /** 该成员在某阶段声明的范围。 */
    fun scopesFor(conversationKey: String, stage: String, member: String): List<String> =
        registry[conversationKey]?.get(stage)?.get(member).orEmpty()

    /** 路径是否落在声明范围内。 */
    fun allows(conversationKey: String, stage: String, member: String, path: String): Boolean {
        val scopes = scopesFor(conversationKey, stage, member)
        if (scopes.isEmpty()) return true // 没声明范围 = 不限制（保持旧行为）
        val target = path.trim().replace('\\', '/').trim('/')
        return scopes.any { scope ->
            val prefix = scope.trim('/')
            target == prefix || target.startsWith("$prefix/")
        }
    }

    fun clear(conversationKey: String) {
        registry.remove(conversationKey)
    }

    private fun overlaps(left: String, right: String): Boolean =
        left == right || left.startsWith("$right/") || right.startsWith("$left/")
}
