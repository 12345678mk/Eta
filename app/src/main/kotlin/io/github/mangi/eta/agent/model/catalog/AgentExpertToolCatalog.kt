package io.github.mangi.eta.agent.model.catalog

import org.json.JSONArray
import org.json.JSONObject

/** 团长向用户提议创建新专家；批准后才写入专家目录。 */
internal object AgentExpertToolCatalog {
    const val PROPOSE_EXPERT = "propose_expert"

    fun appendTo(tools: JSONArray) {
        tools.put(
            AgentToolSchema.function(
                name = PROPOSE_EXPERT,
                description = "向用户提议创建一位新的专家（只在团队模式使用）。提议只是候选，用户确认后才会真正创建；" +
                    "批准前不得把该专家用于派发。当现有专家都不合适时使用。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", JSONObject()
                        .put("name", JSONObject().put("type", "string").put("maxLength", 48)
                            .put("description", "小写字母数字与连字符，例如 proto-analyst"))
                        .put("persona", JSONObject().put("type", "string").put("maxLength", 4000)
                            .put("description", "该专家的人设与工作方式"))
                        .put("reason", JSONObject().put("type", "string").put("maxLength", 500)
                            .put("description", "为什么需要这个专家"))
                        .put("tools", JSONObject().put("type", "array").put("maxItems", 12)
                            .put("items", JSONObject().put("type", "string"))
                            .put("description", "可用工具名，必须是当前已注册的工具"))
                        .put("skills", JSONObject().put("type", "array").put("maxItems", 8)
                            .put("items", JSONObject().put("type", "string"))
                            .put("description", "绑定的技能 id")))
                    .put("required", JSONArray().put("name").put("persona").put("reason"))
                    .put("additionalProperties", false),
            ),
        )
    }
}
