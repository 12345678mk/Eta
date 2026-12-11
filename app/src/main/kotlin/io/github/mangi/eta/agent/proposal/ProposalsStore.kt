package io.github.mangi.eta.agent.proposal

import android.content.Context
import io.github.mangi.eta.agent.library.LibraryStore
import io.github.mangi.eta.agent.meeting.MeetingRoomStore
import io.github.mangi.eta.data.model.LibraryEntry
import io.github.mangi.eta.data.model.MeetingSeat
import io.github.mangi.eta.data.model.SeatParams
import org.json.JSONArray
import org.json.JSONObject

/**
 * 待批准提议队列。
 *
 * 两类提议：
 * - `member`：AI 想往某个会议室里加成员（默认必须用户批准才生效）
 * - `library_item`：AI 想把一段内容沉淀进资料库
 *
 * 存 SharedPreferences（不进 Room），便于跨会话查看与清理。
 */
internal object ProposalsStore {
    private const val PREFS = "eta_team_proposals"
    private const val KEY = "proposals"

    const val TYPE_MEMBER = "member"
    const val TYPE_LIBRARY_ITEM = "library_item"

    /** 上限申请：批准后只改**该会话**的上限，别的会话不受影响。 */
    const val TYPE_LIMIT_REQUEST = "limit_request"

    fun list(context: Context): List<JSONObject> {
        val raw = prefs(context).getString(KEY, "[]") ?: "[]"
        val array = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }.reversed()
    }

    fun add(context: Context, type: String, payload: JSONObject): JSONObject {
        val proposal = JSONObject(payload.toString())
            .put("type", type)
            .put("ts", System.currentTimeMillis())
            .put("status", "pending")
        val array = runCatching { JSONArray(prefs(context).getString(KEY, "[]")) }.getOrElse { JSONArray() }
        array.put(proposal)
        prefs(context).edit().putString(KEY, array.toString()).apply()
        return proposal
    }

    fun remove(context: Context, ts: Long) {
        val array = runCatching { JSONArray(prefs(context).getString(KEY, "[]")) }.getOrElse { JSONArray() }
        val kept = JSONArray()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            if (item.optLong("ts") != ts) kept.put(item)
        }
        prefs(context).edit().putString(KEY, kept.toString()).apply()
    }

    /** 批准：按类型落地，然后出队。 */
    fun approve(context: Context, proposal: JSONObject): String = when (proposal.optString("type")) {
        TYPE_MEMBER -> approveMember(context, proposal)
        TYPE_LIBRARY_ITEM -> approveLibraryItem(context, proposal)
        TYPE_LIMIT_REQUEST -> approveLimitRequest(context, proposal)
        else -> "未知的提议类型：${proposal.optString("type")}"
    }

    /**
     * 上限申请落地：写进会话级覆盖，只影响发起申请的那次会话。
     * 会话 id 丢了就退化为全局设置，避免申请白批。
     */
    private fun approveLimitRequest(context: Context, proposal: JSONObject): String {
        val key = proposal.optString("key").trim()
        val definition = io.github.mangi.eta.data.model.LimitCatalog.find(key)
            ?: return "限额项不存在：$key"
        val value = definition.clamp(proposal.optInt("value", definition.defaultValue))
        val conversationId = proposal.optString("conversationId").trim()
        return if (conversationId.isNotEmpty() &&
            io.github.mangi.eta.data.repository.LimitsRepository.setSessionLimit(conversationId, key, value)
        ) {
            "已把本次会话的「${definition.title}」提到 $value${definition.unit}（只影响这次会话）"
        } else {
            runCatching {
                kotlinx.coroutines.runBlocking {
                    io.github.mangi.eta.data.repository.LimitsRepository.setLimit(key, value)
                }
            }
            "会话 id 缺失，已改为全局生效：${definition.title} = $value${definition.unit}"
        }
    }

    private fun approveMember(context: Context, proposal: JSONObject): String {
        val roomId = proposal.optString("roomId").trim()
        if (roomId.isEmpty()) return "提议里没有 roomId，无法落地。"
        val room = MeetingRoomStore.find(context, roomId)
            ?: return "找不到会议室：$roomId"
        val seat = MeetingSeat(
            role = proposal.optString("name").trim().ifEmpty { "new-member" },
            modelId = proposal.optString("modelId").trim(),
            params = SeatParams(
                systemPrompt = proposal.optString("persona").trim(),
                tools = proposal.optJSONArray("tools")?.let { array ->
                    (0 until array.length()).mapNotNull { array.optString(it)?.trim()?.takeIf(String::isNotEmpty) }
                }.orEmpty(),
                skills = proposal.optJSONArray("skills")?.let { array ->
                    (0 until array.length()).mapNotNull { array.optString(it)?.trim()?.takeIf(String::isNotEmpty) }
                }.orEmpty(),
                inherit = false,
            ),
        )
        val updated = room.copy(members = room.members + seat)
        return if (MeetingRoomStore.save(context, updated)) {
            "已把「${seat.role}」加入会议室「${room.name}」"
        } else {
            "写入会议室失败：${room.name}"
        }
    }

    private fun approveLibraryItem(context: Context, proposal: JSONObject): String {
        val id = proposal.optString("id").trim().ifEmpty { "ai-${System.currentTimeMillis()}" }
        val entry = LibraryEntry(
            id = id,
            title = proposal.optString("title").trim().ifEmpty { id },
            summary = proposal.optString("content").trim().take(160),
            source = "ai",
            sourceId = "ai",
            tags = proposal.optJSONArray("tags")?.let { array ->
                (0 until array.length()).mapNotNull { array.optString(it)?.trim()?.takeIf(String::isNotEmpty) }
            }.orEmpty(),
            chars = proposal.optString("content").trim().length,
            updatedAt = System.currentTimeMillis(),
            content = proposal.optString("content").trim(),
        )
        return if (LibraryStore.putEntry(context, entry)) {
            "已把「${entry.title}」写进资料库"
        } else {
            "写入资料库失败"
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
