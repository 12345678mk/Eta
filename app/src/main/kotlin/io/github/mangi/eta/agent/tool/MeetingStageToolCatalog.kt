package io.github.mangi.eta.agent.tool

import io.github.mangi.eta.agent.meeting.MeetingStageStore
import io.github.mangi.eta.agent.model.catalog.AgentToolSchema
import org.json.JSONArray
import org.json.JSONObject

/**
 * `meeting_stage` 工具：团长用它推进会议阶段，界面据此显示进度条。
 *
 * 阶段必须来自房间所选流程的阶段 id，写错会被拒绝并列出可选阶段。
 */
internal object MeetingStageToolCatalog {
    const val TOOL_NAME = "meeting_stage"

    val names = setOf(TOOL_NAME)

    fun appendTo(tools: JSONArray) {
        tools.put(
            AgentToolSchema.function(
                name = TOOL_NAME,
                description = "推进会议室的当前阶段（plan/build/verify 等）。" +
                    "每进入一个阶段就调用一次，界面会显示阶段进度条。" +
                    "阶段 id 必须来自房间所选流程，未知阶段会被拒绝。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", JSONObject()
                        .put(
                            "room_id",
                            JSONObject()
                                .put("type", "string")
                                .put("minLength", 1)
                                .put("maxLength", 120)
                                .put("description", "当前会议室 id。"),
                        )
                        .put(
                            "stage",
                            JSONObject()
                                .put("type", "string")
                                .put("minLength", 1)
                                .put("maxLength", 48)
                                .put("description", "阶段 id（如 plan / build / verify / opinions / synthesis）。"),
                        )
                        .put(
                            "verdict",
                            JSONObject()
                                .put("type", "string")
                                .put("maxLength", 4_000)
                                .put("description", "验收阶段可选：审查角色的结论 JSON " +
                                    "{\"status\":\"pass|fail|blocked\",\"evidence\":[...],\"issues\":[...]}；" +
                                    "没有证据的 pass 会被记为未通过。"),
                        )
                        .put(
                            "note",
                            JSONObject()
                                .put("type", "string")
                                .put("maxLength", 300)
                                .put("description", "可选：这一阶段的进展说明。"),
                        ))
                    .put("required", JSONArray().put("room_id").put("stage"))
                    .put("additionalProperties", false),
            ),
        )
    }
}

/** 阶段推进工具的执行体。 */
internal class MeetingStageExecutor(private val conversationKey: String, private val context: android.content.Context) {

    fun execute(args: JSONObject): String {
        val roomId = args.optString("room_id").trim()
        val stage = args.optString("stage").trim()
        if (roomId.isEmpty() || stage.isEmpty()) {
            return error("INVALID_ARGUMENTS", "room_id 与 stage 不能为空")
        }
        if (conversationKey.isBlank()) {
            return error("NO_CONVERSATION", "当前不在会话里，无法推进阶段")
        }
        val templateId = io.github.mangi.eta.agent.meeting.MeetingRoomStore.find(context, roomId)?.template
            ?: io.github.mangi.eta.data.model.MeetingTemplateCatalog.DEFAULT_ID
        val rawVerdict = args.optString("verdict").trim()
        val verdict = if (rawVerdict.isBlank()) {
            null
        } else {
            io.github.mangi.eta.agent.subagent.TeamStageVerification.parse(rawVerdict)?.let { parsed ->
                val passed = parsed.status == "pass" && parsed.evidence.isNotEmpty()
                io.github.mangi.eta.agent.meeting.MeetingVerification(
                    status = if (passed) "pass" else parsed.status,
                    evidence = parsed.evidence,
                    issues = parsed.issues,
                )
            }
        }
        val result = MeetingStageStore.advance(
            conversationKey = conversationKey,
            roomId = roomId,
            templateId = templateId,
            stageId = stage,
            note = args.optString("note").trim(),
            verification = verdict,
        )
        return JSONObject()
            .put("ok", result.ok)
            .put("code", if (result.ok) "OK" else "STAGE_REJECTED")
            .put("stage", stage)
            .put("message", result.message)
            .toString()
    }

    private fun error(code: String, message: String): String = JSONObject()
        .put("ok", false)
        .put("code", code)
        .put("message", message)
        .toString()
}
