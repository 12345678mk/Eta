package io.github.mangi.eta.agent.meeting

import io.github.mangi.eta.data.model.MeetingTemplateCatalog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/** 验收结论：审查角色给出的证据判定。 */
internal data class MeetingVerification(
    val status: String,
    val evidence: List<String>,
    val issues: List<String>,
)

/** 会议室当前阶段快照。 */
internal data class MeetingStageSnapshot(
    val roomId: String,
    val stageId: String,
    val stageTitle: String,
    val stageIndex: Int,
    val stageTotal: Int,
    val note: String = "",
    val verification: MeetingVerification? = null,
    val updatedAt: Long = 0L,
)

/**
 * 会议阶段状态：团长用 `meeting_stage` 工具推进阶段，界面据此显示进度条。
 *
 * 按会话隔离（一场会一个会话），状态在内存里，会话结束即失效。
 */
internal object MeetingStageStore {
    private val states = ConcurrentHashMap<String, MeetingStageSnapshot>()
    private val flow = MutableStateFlow<Map<String, MeetingStageSnapshot>>(emptyMap())

    val snapshots: StateFlow<Map<String, MeetingStageSnapshot>> = flow.asStateFlow()

    /** 推进到某个阶段；返回展示给模型的一句话。 */
    /** 阶段推进结果：ok=false 表示被拒绝（未知阶段等）。 */
    data class AdvanceResult(val ok: Boolean, val message: String)

    fun advance(
        conversationKey: String,
        roomId: String,
        templateId: String,
        stageId: String,
        note: String = "",
        verification: MeetingVerification? = null,
    ): AdvanceResult {
        val template = MeetingTemplateCatalog.find(templateId)
            ?: MeetingTemplateCatalog.find(MeetingTemplateCatalog.DEFAULT_ID)
        val stages = template?.stages.orEmpty()
        val index = stages.indexOfFirst { it.id == stageId }
        if (index < 0) {
            return AdvanceResult(
                ok = false,
                message = "未知阶段 $stageId；该房间的流程可选阶段：" + stages.joinToString("、") { it.id },
            )
        }
        val stage = stages[index]
        val snapshot = MeetingStageSnapshot(
            roomId = roomId,
            stageId = stage.id,
            stageTitle = stage.title,
            stageIndex = index + 1,
            stageTotal = stages.size,
            note = note,
            verification = verification,
            updatedAt = System.currentTimeMillis(),
        )
        states[conversationKey] = snapshot
        flow.value = states.toMap()
        return AdvanceResult(ok = true, message = "已进入阶段 ${index + 1}/${stages.size}：${stage.title}")
    }

    fun current(conversationKey: String): MeetingStageSnapshot? = states[conversationKey]

    fun clear(conversationKey: String) {
        states.remove(conversationKey)
        flow.value = states.toMap()
    }
}
