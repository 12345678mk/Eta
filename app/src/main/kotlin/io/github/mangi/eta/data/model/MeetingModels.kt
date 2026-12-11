package io.github.mangi.eta.data.model

/** 席位（主持人或成员）的模型参数覆盖。 */
internal data class SeatParams(
    /** off / low / medium / high */
    val thinking: String = "off",
    val contextWindow: Int? = null,
    val systemPrompt: String = "",
    val tools: List<String> = emptyList(),
    val skills: List<String> = emptyList(),
    /** 写入归属：允许修改的路径前缀；为空表示不限制。 */
    val writeScopes: List<String> = emptyList(),
    /** 额外请求参数（JSON 文本），如 temperature / top_p。 */
    val extraBody: String = "{}",
    /** 自定义请求头。 */
    val headers: List<Pair<String, String>> = emptyList(),
    /** true = 跟随上级/全局；false = 使用本席位的自定义值。 */
    val inherit: Boolean = true,
)

/** 一个席位：角色（对应专家 id）+ 模型 + 参数。 */
internal data class MeetingSeat(
    val role: String,
    val providerId: String = "",
    val modelId: String = "",
    val params: SeatParams = SeatParams(),
)

/**
 * 会议预算。
 *
 * 0 = 跟随「设置 → 限制」里的会议室上限（推荐，改一处全局生效）；
 * 非 0 = 这个房间单独定值，优先于限制页。
 * AI 可以在额度不够时用 `request_limit` 申请提高，用户批准后只影响本次会话。
 */
internal data class MeetingBudget(
    val maxCalls: Int = 0,
    val maxTokens: Int = 0,
    val parallel: Int = 0,
    val maxMembers: Int = 0,
)

/** 流程模板的一个阶段。 */
internal data class MeetingStageSpec(
    val id: String,
    val title: String,
    /** host = 主持人，members = 全体成员，reviewers = 审查角色。 */
    val actor: String,
    val inputs: List<String> = emptyList(),
    val instruction: String = "",
    /** 该阶段要求成员给出带证据的验收 JSON。 */
    val verification: Boolean = false,
)

/** 流程模板：阶段顺序与角色分工。 */
internal data class MeetingTemplate(
    val id: String,
    val title: String,
    val description: String,
    val minParticipants: Int,
    val stages: List<MeetingStageSpec>,
)

/** 会议室。 */
internal data class MeetingRoom(
    val id: String,
    val name: String,
    val description: String = "",
    val template: String = MeetingTemplateCatalog.DEFAULT_ID,
    val host: MeetingSeat,
    val members: List<MeetingSeat> = emptyList(),
    /** ask = 每次增员都要用户批准；auto = 房间允许自主增员（留审计）。 */
    val memberApproval: String = "ask",
    /**
     * 团长自主权：true 时主智能体可以直接自己动手干活，不必把活全派给成员。
     *
     * 默认 false（保持「团长只调度」的旧行为）；由用户在会议室配置页打开。
     * 打开后仍可派发，只是不再被强制要求派发。
     */
    val hostAutonomy: Boolean = false,
    val budget: MeetingBudget = MeetingBudget(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

/** 内置流程模板目录。 */
internal object MeetingTemplateCatalog {
    const val DEFAULT_ID = "plan-build-verify"

    val ALL: List<MeetingTemplate> = listOf(
        MeetingTemplate(
            id = "opinions-synthesis",
            title = "各抒己见 · 主持汇总",
            description = "各成员独立给意见 → 主持人汇总共识、分歧与行动建议",
            minParticipants = 2,
            stages = listOf(
                MeetingStageSpec(
                    "opinions", "独立发表意见", "members",
                    instruction = "针对用户问题独立发表你的观点、核心依据与具体建议；本阶段不接收其他成员发言。",
                ),
                MeetingStageSpec(
                    "synthesis", "主持人汇总", "host", listOf("opinions"),
                    instruction = "整合所有成员的独立观点，提炼核心共识、关键分歧与可执行的下一步建议，最终决策权留给用户。",
                ),
            ),
        ),
        MeetingTemplate(
            id = DEFAULT_ID,
            title = "计划 → 实施 → 验证",
            description = "主持人出计划 → 成员按各自范围实施 → 审查角色独立验收（需证据）",
            minParticipants = 2,
            stages = listOf(
                MeetingStageSpec(
                    "plan", "约束与计划", "host",
                    instruction = "根据授权任务形成可实施计划、约束、产物和可验证的验收条件；本阶段不实施。",
                ),
                MeetingStageSpec(
                    "build", "实施", "members", listOf("plan"),
                    instruction = "按计划实际实施，记录改动与产物引用、可复核证据和阻塞，不把计划当成完成。",
                ),
                MeetingStageSpec(
                    "verify", "独立验证", "reviewers", listOf("plan", "build"),
                    instruction = "独立验证实际产物与验收证据；不得凭作者声称成功就通过。" +
                        "返回 JSON：{\"status\":\"pass|fail|blocked\",\"evidence\":[\"可复核证据\"],\"issues\":[\"未通过事项\"]}。",
                    verification = true,
                ),
            ),
        ),
        MeetingTemplate(
            id = "independent-review",
            title = "独立初审 · 交叉复核 · 裁决",
            description = "成员独立审查 → 交叉复核他人问题 → 主持人裁决（不能以多数票替代证据）",
            minParticipants = 2,
            stages = listOf(
                MeetingStageSpec(
                    "audit", "独立初审", "members",
                    instruction = "独立审查用户材料，逐项给出位置、证据、严重度与触发条件；本阶段不接收他人初审。",
                ),
                MeetingStageSpec(
                    "recheck", "交叉复核", "members", listOf("audit"),
                    instruction = "只复核交给你的另一位审查者的问题及对应材料，逐项确认、排除或未决，并说明证据。",
                ),
                MeetingStageSpec(
                    "decision", "争议裁决", "host", listOf("audit", "recheck"),
                    instruction = "去重问题，保留原始证据、严重度、复核状态与未决项；不能以多数票替代证据。",
                ),
            ),
        ),
    )

    fun find(id: String): MeetingTemplate? = ALL.firstOrNull { it.id == id }
}
