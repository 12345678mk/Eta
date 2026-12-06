package io.github.mangi.eta.agent.model.catalog

import org.json.JSONArray
import org.json.JSONObject

/** 选项交互工具：模型在拿不准或出现分歧时向用户征求选择。 */
internal object AgentInteractionToolCatalog {
    fun appendTo(tools: JSONArray) {
        tools.put(
            AgentToolSchema.function(
                name = "ask_user",
                description = "当目标存在多种合理做法、缺少关键信息或存在分歧时，向用户弹出选项征求意见。" +
                    "仅在确实影响执行结果时使用；一次只问一个问题，选项 2~4 个。" +
                    "返回 {ok,selections,custom,reason}；用户可能选择自定义输入或超时。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", JSONObject()
                        .put("question", JSONObject().put("type", "string")
                            .put("minLength", 1).put("maxLength", 500)
                            .put("description", "要问用户的问题，一句话。"))
                        .put("options", JSONObject().put("type", "array")
                            .put("minItems", 2).put("maxItems", 4)
                            .put("description", "候选选项。id 用简短英文/数字，label 给用户看。")
                            .put("items", JSONObject().put("type", "object")
                                .put("properties", JSONObject()
                                    .put("id", JSONObject().put("type", "string").put("maxLength", 32))
                                    .put("label", JSONObject().put("type", "string").put("maxLength", 80))
                                    .put("detail", JSONObject().put("type", "string").put("maxLength", 200)))
                                .put("required", JSONArray().put("id").put("label"))))
                        .put("multi_select", JSONObject().put("type", "boolean").put("default", false)
                            .put("description", "是否允许多选。"))
                        .put("timeout_seconds", JSONObject().put("type", "integer")
                            .put("minimum", 15).put("maximum", 600).put("default", 120)
                            .put("description", "等待用户选择的最长秒数。")))
                    .put("required", JSONArray().put("question").put("options"))
                    .put("additionalProperties", false),
            ),
        )
    }
}
