package io.github.mangi.eta.agent.tool

import android.content.Context
import io.github.mangi.eta.agent.model.catalog.AgentToolSchema
import io.github.mangi.eta.agent.proposal.ProposalsStore
import org.json.JSONArray
import org.json.JSONObject

/**
 * 提议类工具：AI 不能自己把人塞进会议室、也不能自己往资料库里写东西——
 * 它只能**提议**，由用户批准后才生效。
 */
internal object AgentProposalToolCatalog {
    const val PROPOSE_MEMBER = "propose_member"
    const val PROPOSE_LIBRARY_ITEM = "propose_library_item"
    const val REQUEST_LIMIT = "request_limit"

    val names = setOf(PROPOSE_MEMBER, PROPOSE_LIBRARY_ITEM, REQUEST_LIMIT)

    fun appendTo(tools: JSONArray) {
        tools.put(memberSchema())
        tools.put(libraryItemSchema())
        tools.put(requestLimitSchema())
    }

    /**
     * 上限申请：当前会话的额度不够时，向用户申请提高某一项上限。
     * 批准后只影响**本次会话**，别的会话不受影响。
     */
    private fun requestLimitSchema(): JSONObject = AgentToolSchema.function(
        name = REQUEST_LIMIT,
        description = "当前会话的某项上限/预算不够用时，向用户申请提高它。" +
            "提交后进入待批准队列，用户同意后本次会话立刻按新值执行；被拒绝就继续用原值。" +
            "额度够用就不要申请。key 必须取限额表里的键名，例如 room.maxCalls、room.maxTokens、terminal.outputChars。",
        parameters = JSONObject()
            .put("type", "object")
            .put("properties", JSONObject()
                .put(
                    "key",
                    JSONObject()
                        .put("type", "string")
                        .put("minLength", 1)
                        .put("maxLength", 64)
                        .put("description", "要调整的限额键名，如 room.maxCalls。"),
                )
                .put(
                    "value",
                    JSONObject()
                        .put("type", "integer")
                        .put("minimum", 0)
                        .put("maximum", 200_000_000)
                        .put("description", "申请的新值（整数）。"),
                )
                .put(
                    "reason",
                    JSONObject()
                        .put("type", "string")
                        .put("minLength", 1)
                        .put("maxLength", 500)
                        .put("description", "为什么需要提高：任务规模、还差多少、用来做什么。"),
                ))
            .put("required", JSONArray().put("key").put("value").put("reason"))
            .put("additionalProperties", false),
    )

    private fun memberSchema(): JSONObject = AgentToolSchema.function(
        name = PROPOSE_MEMBER,
        description = "向用户提议往某个会议室里增加一位成员。" +
            "提议不会立刻生效：它会进入待批准队列，用户同意后成员才入席。" +
            "只有确实需要新角色时才提议，不要重复提议已存在的成员。",
        parameters = JSONObject()
            .put("type", "object")
            .put("properties", JSONObject()
                .put(
                    "room_id",
                    JSONObject()
                        .put("type", "string")
                        .put("minLength", 1)
                        .put("maxLength", 120)
                        .put("description", "目标会议室 id（你当前所在会议室的 id）。"),
                )
                .put(
                    "name",
                    JSONObject()
                        .put("type", "string")
                        .put("minLength", 1)
                        .put("maxLength", 48)
                        .put("description", "成员角色名（kebab-case），如 security-auditor。"),
                )
                .put(
                    "persona",
                    JSONObject()
                        .put("type", "string")
                        .put("maxLength", 2_000)
                        .put("description", "这位成员的人设与工作方式。"),
                )
                .put(
                    "tools",
                    JSONObject()
                        .put("type", "array")
                        .put("items", JSONObject().put("type", "string").put("maxLength", 48))
                        .put("maxItems", 16)
                        .put("description", "该成员需要的工具白名单。"),
                )
                .put(
                    "skills",
                    JSONObject()
                        .put("type", "array")
                        .put("items", JSONObject().put("type", "string").put("maxLength", 48))
                        .put("maxItems", 8)
                        .put("description", "该成员绑定的技能 id。"),
                )
                .put(
                    "model_id",
                    JSONObject()
                        .put("type", "string")
                        .put("maxLength", 120)
                        .put("description", "该成员使用的模型 id；留空则跟随全局。"),
                )
                .put(
                    "reason",
                    JSONObject()
                        .put("type", "string")
                        .put("maxLength", 500)
                        .put("description", "为什么需要这位成员。"),
                ))
            .put("required", JSONArray().put("room_id").put("name").put("reason"))
            .put("additionalProperties", false),
    )

    private fun libraryItemSchema(): JSONObject = AgentToolSchema.function(
        name = PROPOSE_LIBRARY_ITEM,
        description = "向用户提议把一段内容沉淀进资料库（例如本次任务总结出的结论、排查方法）。" +
            "同样需要用户批准后才入库；入库后任何会话都能检索到。",
        parameters = JSONObject()
            .put("type", "object")
            .put("properties", JSONObject()
                .put(
                    "title",
                    JSONObject()
                        .put("type", "string")
                        .put("minLength", 1)
                        .put("maxLength", 120)
                        .put("description", "条目标题。"),
                )
                .put(
                    "content",
                    JSONObject()
                        .put("type", "string")
                        .put("minLength", 1)
                        .put("maxLength", 60_000)
                        .put("description", "条目的正文。"),
                )
                .put(
                    "tags",
                    JSONObject()
                        .put("type", "array")
                        .put("items", JSONObject().put("type", "string").put("maxLength", 40))
                        .put("maxItems", 8)
                        .put("description", "标签，便于以后检索。"),
                )
                .put(
                    "id",
                    JSONObject()
                        .put("type", "string")
                        .put("maxLength", 120)
                        .put("description", "可选：自定义条目 id；留空自动生成。"),
                )
                .put(
                    "reason",
                    JSONObject()
                        .put("type", "string")
                        .put("maxLength", 500)
                        .put("description", "为什么值得沉淀。"),
                ))
            .put("required", JSONArray().put("title").put("content"))
            .put("additionalProperties", false),
    )
}

/** 提议工具的执行体。 */
internal class ProposalExecutor(private val context: Context) {

    fun execute(toolName: String, args: JSONObject): String = when (toolName) {
        AgentProposalToolCatalog.PROPOSE_MEMBER -> proposeMember(args)
        AgentProposalToolCatalog.PROPOSE_LIBRARY_ITEM -> proposeLibraryItem(args)
        AgentProposalToolCatalog.REQUEST_LIMIT -> requestLimit(args)
        else -> JSONObject().put("ok", false).put("code", "UNKNOWN_PROPOSAL_TOOL").toString()
    }

    private fun proposeMember(args: JSONObject): String {
        val roomId = args.optString("room_id").trim()
        val name = args.optString("name").trim()
        val reason = args.optString("reason").trim()
        if (roomId.isEmpty() || name.isEmpty()) {
            return JSONObject()
                .put("ok", false)
                .put("code", "INVALID_ARGUMENTS")
                .put("message", "room_id 与 name 不能为空")
                .toString()
        }
        val payload = JSONObject()
            .put("roomId", roomId)
            .put("name", name)
            .put("persona", args.optString("persona").trim())
            .put("modelId", args.optString("model_id").trim())
            .put("reason", reason)
            .put("tools", args.optJSONArray("tools") ?: JSONArray())
            .put("skills", args.optJSONArray("skills") ?: JSONArray())
        val proposal = ProposalsStore.add(context, ProposalsStore.TYPE_MEMBER, payload)
        return JSONObject()
            .put("ok", true)
            .put("status", "pending_approval")
            .put("ts", proposal.optLong("ts"))
            .put("message", "已向用户提议新增成员「$name」，等用户批准后才入席；请继续用现有成员推进，不要等待。")
            .toString()
    }

    private fun requestLimit(args: JSONObject): String {
        val key = args.optString("key").trim()
        val reason = args.optString("reason").trim()
        val definition = io.github.mangi.eta.data.model.LimitCatalog.find(key)
            ?: return JSONObject()
                .put("ok", false)
                .put("code", "UNKNOWN_LIMIT_KEY")
                .put("message", "没有这个限额项：$key。可用键名见系统提示里的限额表。")
                .toString()
        val requested = args.optInt("value", definition.defaultValue)
        val clamped = definition.clamp(requested)
        val current = io.github.mangi.eta.data.repository.LimitsRepository.limit(
            key,
            io.github.mangi.eta.agent.expert.CurrentConversation.id,
        )
        if (clamped <= current) {
            return JSONObject()
                .put("ok", false)
                .put("code", "NOT_AN_INCREASE")
                .put("current", current)
                .put("message", "申请值 $clamped 不高于当前值 $current，无需申请。")
                .toString()
        }
        val payload = JSONObject()
            .put("conversationId", io.github.mangi.eta.agent.expert.CurrentConversation.id.orEmpty())
            .put("key", key)
            .put("title", definition.title)
            .put("value", clamped)
            .put("current", current)
            .put("unit", definition.unit)
            .put("reason", reason)
        val proposal = ProposalsStore.add(context, ProposalsStore.TYPE_LIMIT_REQUEST, payload)
        return JSONObject()
            .put("ok", true)
            .put("status", "pending_approval")
            .put("ts", proposal.optLong("ts"))
            .put("current", current)
            .put("requested", clamped)
            .put("message", "已向用户申请把「${definition.title}」从 $current${definition.unit} 提到 " +
                "$clamped${definition.unit}，等用户批准后本次会话生效；先按现有额度继续，不要空等。")
            .toString()
    }

    private fun proposeLibraryItem(args: JSONObject): String {
        val title = args.optString("title").trim()
        val content = args.optString("content").trim()
        if (title.isEmpty() || content.isEmpty()) {
            return JSONObject()
                .put("ok", false)
                .put("code", "INVALID_ARGUMENTS")
                .put("message", "title 与 content 不能为空")
                .toString()
        }
        val payload = JSONObject()
            .put("id", args.optString("id").trim())
            .put("title", title)
            .put("content", content)
            .put("reason", args.optString("reason").trim())
            .put("tags", args.optJSONArray("tags") ?: JSONArray())
        val proposal = ProposalsStore.add(context, ProposalsStore.TYPE_LIBRARY_ITEM, payload)
        return JSONObject()
            .put("ok", true)
            .put("status", "pending_approval")
            .put("ts", proposal.optLong("ts"))
            .put("message", "已向用户提议沉淀「$title」到资料库，等用户批准。")
            .toString()
    }
}
