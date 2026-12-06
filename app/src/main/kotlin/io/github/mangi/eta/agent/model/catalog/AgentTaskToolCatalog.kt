package io.github.mangi.eta.agent.model.catalog

import org.json.JSONArray
import org.json.JSONObject

/** 让模型自己维护任务清单，供底部进度条展示。 */
internal object AgentTaskToolCatalog {
    const val UPDATE_TASK_LIST = "update_task_list"

    fun appendTo(tools: JSONArray) {
        tools.put(
            AgentToolSchema.function(
                name = UPDATE_TASK_LIST,
                description = "维护当前任务清单（最多 12 项），用于让用户看到进度。每轮最多调用一次；" +
                    "开始时列出全部项，之后随进展更新状态。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", JSONObject()
                        .put("items", JSONObject().put("type", "array")
                            .put("maxItems", 12)
                            .put("items", JSONObject().put("type", "object")
                                .put("properties", JSONObject()
                                    .put("title", JSONObject().put("type", "string").put("maxLength", 80))
                                    .put("status", JSONObject().put("type", "string")
                                        .put("enum", JSONArray().put("todo").put("doing").put("done").put("failed"))))
                                .put("required", JSONArray().put("title").put("status")))))
                    .put("required", JSONArray().put("items"))
                    .put("additionalProperties", false),
            ),
        )
    }
}
