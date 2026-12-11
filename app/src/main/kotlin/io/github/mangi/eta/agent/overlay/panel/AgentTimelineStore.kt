package io.github.mangi.eta.agent.overlay.panel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.mangi.eta.agent.runtime.ipc.AgentEvent

/**
 * 任务时间线：把 AgentEvent 折叠成「可读的步骤列表」，供任务面板展示。
 *
 * 与浮窗胶囊共用同一份事件流（由 EtaAssistantOverlayService 转发），
 * 不额外向 runtime 订阅，避免与浮窗抢事件。
 */
internal object AgentTimelineStore {

    const val STALL_THRESHOLD_MS = 90_000L
    private const val MAX_STEPS = 200

    enum class Kind { RUN, ROUND, TOOL, SUBAGENT, RETRY, COMPACT, TEXT, WARN }

    enum class Status { RUNNING, OK, FAILED, INFO }

    data class Step(
        val key: String,
        val kind: Kind,
        val title: String,
        val detail: String = "",
        val status: Status = Status.INFO,
        val round: Int = 0,
        val at: Long = System.currentTimeMillis(),
        val tokens: Int = 0,
        val durationMs: Long? = null,
    )

    data class State(
        val runId: String = "",
        val phase: String = "idle",
        val steps: List<Step> = emptyList(),
        val lastEventAt: Long = 0L,
        val totalTokens: Int = 0,
    ) {
        fun stalled(now: Long = System.currentTimeMillis()): Boolean =
            phase == "running" && lastEventAt > 0 && now - lastEventAt > STALL_THRESHOLD_MS
    }

    var state by mutableStateOf(State())
        private set

    fun reset() {
        state = State()
    }

    /**
     * 用户点了「停止任务」：**先改状态再发取消**。
     *
     * 取消是异步的（要 bind 服务、等服务回执），期间如果状态还是 running，
     * 浮窗就会继续显示、计时继续走——用户看到的就是「点了没反应」。
     * 这里立刻把 phase 置为 stopped，所有依赖 running 的界面立即收手。
     */
    fun markStopped(reason: String = "用户停止") {
        val current = state
        if (current.phase != "running") return
        state = current.copy(
            phase = "stopped",
            steps = (current.steps + Step(
                key = "stop",
                kind = Kind.RUN,
                title = "已停止",
                detail = reason,
                status = Status.INFO,
            )).takeLast(MAX_STEPS),
            lastEventAt = System.currentTimeMillis(),
        )
    }

    /** 任务已结束（done/failed/stopped）或没有任何步骤时，浮层就该消失。 */
    fun isShowing(): Boolean = state.phase == "running" && state.steps.isNotEmpty()

    fun onEvent(runId: String, event: AgentEvent) {
        val now = System.currentTimeMillis()
        if (state.runId != runId) {
            state = State(runId = runId, phase = "running", steps = emptyList(), lastEventAt = now)
        }
        var steps = state.steps
        var phase = state.phase

        fun add(step: Step) {
            steps = (steps + step).takeLast(MAX_STEPS)
        }

        fun update(key: String, transform: (Step) -> Step) {
            steps = steps.map { if (it.key == key) transform(it) else it }
        }

        when (event) {
            is AgentEvent.RunStarted -> {
                io.github.mangi.eta.agent.tool.AgentTaskListStore.reset()
                phase = "running"
                add(Step("run", Kind.RUN, "开始执行", "工具 ${event.toolCount} 个，图片 ${event.initialImages} 张"))
            }
            is AgentEvent.RoundStarted -> {
                add(Step("round-${event.round}", Kind.ROUND, "第 ${event.round} 轮", "上下文 ${event.messageCount} 条", round = event.round))
            }
            is AgentEvent.ProviderRequestStarted -> {
                update("round-${event.round}") { it.copy(detail = "等待模型响应…") }
            }
            is AgentEvent.ModelRetryScheduled -> {
                add(
                    Step(
                        key = "retry-${event.round}-${event.attempt}",
                        kind = Kind.RETRY,
                        title = "模型重试 ${event.attempt}/${event.maxAttempts}",
                        detail = "${event.delayMs / 1000}s 后重试（${event.reasonCode}）",
                        status = Status.FAILED,
                        round = event.round,
                    ),
                )
            }
            is AgentEvent.ToolStarted -> {
                add(
                    Step(
                        key = "tool-${event.toolCallId}",
                        kind = Kind.TOOL,
                        title = event.name,
                        detail = event.argsPreview.take(160),
                        status = Status.RUNNING,
                        round = event.round,
                    ),
                )
            }
            is AgentEvent.ToolFinished -> {
                update("tool-${event.toolCallId}") {
                    it.copy(
                        status = Status.OK,
                        detail = event.resultSummary.take(200),
                        durationMs = (now - it.at).coerceAtLeast(0L),
                    )
                }
            }
            is AgentEvent.SubagentProgress -> {
                add(
                    Step(
                        key = "sub-${event.toolCallId}",
                        kind = Kind.SUBAGENT,
                        title = "子代理 ${event.subagentType}",
                        detail = event.snapshotJson.take(160),
                        status = Status.RUNNING,
                        round = event.round,
                    ),
                )
            }
            is AgentEvent.ContextCompaction -> {
                add(
                    Step(
                        key = "compact-${event.operationId}",
                        kind = Kind.COMPACT,
                        title = "上下文压缩",
                        detail = "${event.phase}  ${event.tokensBefore ?: "-"} → ${event.tokensAfter ?: "-"}",
                        status = Status.INFO,
                    ),
                )
            }
            is AgentEvent.UsageReceived -> {
                val used = (event.usage.inputTokens ?: 0) + (event.usage.outputTokens ?: 0)
                if (used > 0) {
                    val lastIndex = steps.lastIndex
                    if (lastIndex >= 0) {
                        steps = steps.toMutableList().also { list ->
                            list[lastIndex] = list[lastIndex].copy(tokens = list[lastIndex].tokens + used)
                        }
                    }
                    state = state.copy(totalTokens = state.totalTokens + used)
                }
            }
            is AgentEvent.RunFinished -> {
                phase = "done"
                add(Step("end", Kind.RUN, "执行完成", status = Status.OK))
            }
            is AgentEvent.RunFailed -> {
                phase = "failed"
                add(Step("end", Kind.RUN, "执行失败", detail = event.reason.take(200), status = Status.FAILED))
            }
            else -> Unit
        }

        state = state.copy(phase = phase, steps = steps, lastEventAt = now)
    }
}
