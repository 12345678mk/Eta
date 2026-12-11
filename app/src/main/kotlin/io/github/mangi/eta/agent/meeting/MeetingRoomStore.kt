package io.github.mangi.eta.agent.meeting

import android.content.Context
import io.github.mangi.eta.agent.terminal.TerminalPrivateStorage
import io.github.mangi.eta.data.model.MeetingBudget
import io.github.mangi.eta.data.model.MeetingRoom
import io.github.mangi.eta.data.model.MeetingSeat
import io.github.mangi.eta.data.model.SeatParams
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 会议室存储：`workspace/rooms/<id>.json`。
 *
 * 存文件而不是数据库，方便手改、备份与迁移；页面与运行期都从这里读。
 */
internal object MeetingRoomStore {
    private const val DIR = "rooms"

    fun roomsDir(context: Context): File {
        val root = TerminalPrivateStorage.workspace(context.filesDir)
        val dir = File(root, DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun list(context: Context): List<MeetingRoom> {
        val files = runCatching { roomsDir(context).listFiles() }.getOrNull() ?: return emptyList()
        return files.orEmpty()
            .filter { it.isFile && it.name.endsWith(".json") }
            .mapNotNull { file -> runCatching { parse(file.readText()) }.getOrNull() }
            .sortedByDescending { it.updatedAt }
    }

    fun find(context: Context, id: String): MeetingRoom? {
        val file = File(roomsDir(context), "$id.json")
        if (!file.isFile) return null
        return runCatching { parse(file.readText()) }.getOrNull()
    }

    fun save(context: Context, room: MeetingRoom): Boolean {
        val file = File(roomsDir(context), "${room.id}.json")
        return runCatching {
            file.writeText(render(room.copy(updatedAt = System.currentTimeMillis())), Charsets.UTF_8)
        }.isSuccess
    }

    fun delete(context: Context, id: String): Boolean {
        val file = File(roomsDir(context), "$id.json")
        return runCatching { file.delete() }.getOrDefault(false)
    }

    /** 新建一个会议室。 */
    fun create(
        context: Context,
        name: String,
        templateId: String,
        host: MeetingSeat,
        members: List<MeetingSeat>,
        description: String = "",
    ): MeetingRoom {
        val id = (name.trim().ifEmpty { "room" }.lowercase()
            .replace(Regex("[^a-z0-9\\u4e00-\\u9fa5-]+"), "-")
            .trim('-')
            .ifEmpty { "room" }) + "-" + System.currentTimeMillis().toString(36).takeLast(4)
        val room = MeetingRoom(
            id = id,
            name = name.trim().ifEmpty { "未命名会议室" },
            description = description,
            template = templateId,
            host = host,
            members = members,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
        )
        save(context, room)
        return room
    }

    // —— 序列化 ——

    private fun render(room: MeetingRoom): String = JSONObject()
        .put("version", 1)
        .put("id", room.id)
        .put("name", room.name)
        .put("description", room.description)
        .put("template", room.template)
        .put("host", renderSeat(room.host))
        .put("members", JSONArray().also { array -> room.members.forEach { array.put(renderSeat(it)) } })
        .put("memberApproval", room.memberApproval)
        .put("hostAutonomy", room.hostAutonomy)
        .put(
            "budget",
            JSONObject()
                .put("maxCalls", room.budget.maxCalls)
                .put("maxTokens", room.budget.maxTokens)
                .put("parallel", room.budget.parallel)
                .put("maxMembers", room.budget.maxMembers),
        )
        .put("createdAt", room.createdAt)
        .put("updatedAt", room.updatedAt)
        .toString()

    private fun renderSeat(seat: MeetingSeat): JSONObject = JSONObject()
        .put("role", seat.role)
        .put("providerId", seat.providerId)
        .put("modelId", seat.modelId)
        .put(
            "params",
            JSONObject()
                .put("thinking", seat.params.thinking)
                .put(
                    "contextWindow",
                    seat.params.contextWindow ?: JSONObject.NULL,
                )
                .put("systemPrompt", seat.params.systemPrompt)
                .put("tools", JSONArray(seat.params.tools))
                .put("skills", JSONArray(seat.params.skills))
                .put("writeScopes", JSONArray(seat.params.writeScopes))
                .put("extraBody", seat.params.extraBody)
                .put(
                    "headers",
                    JSONArray().also { array ->
                        seat.params.headers.forEach { (name, value) ->
                            array.put(JSONObject().put("name", name).put("value", value))
                        }
                    },
                )
                .put("inherit", seat.params.inherit),
        )

    private fun parse(text: String): MeetingRoom {
        val root = JSONObject(text)
        val budgetJson = root.optJSONObject("budget")
        return MeetingRoom(
            id = root.optString("id").trim(),
            name = root.optString("name").trim(),
            description = root.optString("description").trim(),
            template = root.optString("template").trim().ifEmpty { io.github.mangi.eta.data.model.MeetingTemplateCatalog.DEFAULT_ID },
            host = parseSeat(root.optJSONObject("host")),
            members = root.optJSONArray("members")?.let { array ->
                (0 until array.length()).mapNotNull { array.optJSONObject(it) }.map { parseSeat(it) }
            }.orEmpty(),
            memberApproval = root.optString("memberApproval").trim().ifEmpty { "ask" },
            hostAutonomy = root.optBoolean("hostAutonomy", false),
            budget = MeetingBudget(
                // 老房间存的是旧默认值（12 / 20 万 / 4 / 8），这些值当年是写死的；
                // 读到时归一成 0（跟随限制页），否则用户会一直被低额度卡着。
                maxCalls = normalizeLegacy(budgetJson?.optInt("maxCalls", 0) ?: 0, 12),
                maxTokens = normalizeLegacy(budgetJson?.optInt("maxTokens", 0) ?: 0, 200_000),
                parallel = normalizeLegacy(budgetJson?.optInt("parallel", 0) ?: 0, 4),
                maxMembers = normalizeLegacy(budgetJson?.optInt("maxMembers", 0) ?: 0, 8),
            ),
            createdAt = root.optLong("createdAt", 0L),
            updatedAt = root.optLong("updatedAt", 0L),
        )
    }

    /** 旧默认值一律视为「跟随限制页」，只保留用户自己改过的值。 */
    private fun normalizeLegacy(value: Int, legacyDefault: Int): Int =
        if (value == legacyDefault) 0 else value

    private fun parseSeat(json: JSONObject?): MeetingSeat {
        if (json == null) return MeetingSeat(role = "analyst")
        val paramsJson = json.optJSONObject("params")
        return MeetingSeat(
            role = json.optString("role").trim().ifEmpty { "analyst" },
            providerId = json.optString("providerId").trim(),
            modelId = json.optString("modelId").trim(),
            params = SeatParams(
                thinking = paramsJson?.optString("thinking")?.trim()?.ifEmpty { "off" } ?: "off",
                contextWindow = paramsJson?.optInt("contextWindow", 0)?.takeIf { it > 0 },
                systemPrompt = paramsJson?.optString("systemPrompt").orEmpty(),
                tools = paramsJson?.optJSONArray("tools")?.let { array ->
                    (0 until array.length()).mapNotNull { array.optString(it)?.trim()?.takeIf(String::isNotEmpty) }
                }.orEmpty(),
                skills = paramsJson?.optJSONArray("skills")?.let { array ->
                    (0 until array.length()).mapNotNull { array.optString(it)?.trim()?.takeIf(String::isNotEmpty) }
                }.orEmpty(),
                writeScopes = paramsJson?.optJSONArray("writeScopes")?.let { array ->
                    (0 until array.length()).mapNotNull { array.optString(it)?.trim()?.takeIf(String::isNotEmpty) }
                }.orEmpty(),
                extraBody = paramsJson?.optString("extraBody")?.trim()?.ifEmpty { "{}" } ?: "{}",
                headers = paramsJson?.optJSONArray("headers")?.let { array ->
                    (0 until array.length()).mapNotNull { index ->
                        val item = array.optJSONObject(index) ?: return@mapNotNull null
                        val name = item.optString("name").trim()
                        if (name.isEmpty()) null else name to item.optString("value")
                    }
                }.orEmpty(),
                inherit = paramsJson?.optBoolean("inherit", true) ?: true,
            ),
        )
    }
}
