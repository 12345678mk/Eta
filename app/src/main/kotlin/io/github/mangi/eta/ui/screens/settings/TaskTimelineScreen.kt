package io.github.mangi.eta.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.agent.overlay.panel.AgentTimelineStore
import io.github.mangi.eta.agent.overlay.panel.AgentTimelineStore.Kind
import io.github.mangi.eta.agent.overlay.panel.AgentTimelineStore.Status
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeClient
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ScaffoldPage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 任务可视化面板：实时时间线 + 停滞提示 + 字号缩放 + 仅看工具调用。
 * 数据来自 AgentTimelineStore（与浮窗共用同一事件流）。
 */
@Composable
internal fun TaskTimelineScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val state = AgentTimelineStore.state
    var scaled by remember { mutableStateOf(1) }   // 0 小 / 1 中 / 2 大
    var toolsOnly by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val stalled = state.stalled(now)
    val fontSize = when (scaled) { 0 -> 11.sp; 2 -> 16.sp; else -> 13.sp }
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val staleSec = if (state.lastEventAt > 0) (now - state.lastEventAt) / 1000 else 0

    ScaffoldPage(title = "任务面板", onBack = onBack) {
        item(key = "panel_head") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                BasicComponent(
                    title = when (state.phase) {
                        "running" -> if (stalled) "疑似卡住" else "执行中"
                        "done" -> "已完成"
                        "failed" -> "已失败"
                        else -> "空闲"
                    },
                    summary = if (state.steps.isEmpty()) {
                        "暂无运行数据（发起一次对话后这里会有时间线）"
                    } else {
                        "运行 ${state.runId.take(8)} · ${state.steps.size} 步 · 最近事件 ${staleSec}s 前"
                    },
                    enabled = false,
                )
                Row(Modifier.padding(horizontal = 4.dp)) {
                    BasicComponent(
                        title = "字号：${when (scaled) { 0 -> "小"; 2 -> "大"; else -> "中" }}",
                        summary = "点击切换",
                        onClick = { scaled = (scaled + 1) % 3 },
                    )
                    BasicComponent(
                        title = if (toolsOnly) "仅看工具：开" else "仅看工具：关",
                        onClick = { toolsOnly = !toolsOnly },
                    )
                    BasicComponent(title = "清空", onClick = { AgentTimelineStore.reset() })
                    BasicComponent(
                        title = "停止任务",
                        summary = if (state.phase == "running") "取消当前 run" else "无运行中任务",
                        onClick = {
                            val runId = state.runId
                            if (runId.isNotBlank() && state.phase == "running") {
                                scope.launch(Dispatchers.IO) {
                                    AgentRuntimeClient(context, AndroidAgentLogger).cancelRun(runId)
                                }
                            }
                        },
                    )
                }
            }
            if (stalled) {
                FooterHint(text = "超过 ${AgentTimelineStore.STALL_THRESHOLD_MS / 1000}s 没有新事件，可能卡住或进入循环；可停止当前任务后重新发起。")
            }
        }

        val visible = state.steps.filter { !toolsOnly || it.kind == Kind.TOOL || it.kind == Kind.SUBAGENT || it.kind == Kind.RUN }
        item(key = "panel_steps_title") { SmallTitle("步骤（${visible.size}）") }

        visible.forEachIndexed { index, step ->
            item(key = "step_${step.key}_$index") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 8.dp),
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Row {
                            Text(
                                text = timeFormat.format(Date(step.at)),
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Text(
                                text = "  " + prefixOf(step.kind) + step.title,
                                fontSize = fontSize,
                                color = when (step.status) {
                                    Status.FAILED -> MiuixTheme.colorScheme.error
                                    Status.RUNNING -> MiuixTheme.colorScheme.primary
                                    else -> MiuixTheme.colorScheme.onSurface
                                },
                            )
                        }
                        val meta = buildString {
                            if (step.durationMs != null) append("耗时 ").append(step.durationMs / 1000.0).append("s")
                            if (step.tokens > 0) {
                                if (isNotBlank()) append(" · ")
                                append("token ").append(step.tokens)
                            }
                        }
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                fontSize = 10.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                            )
                        }
                        if (step.detail.isNotBlank()) {
                            Text(
                                text = step.detail,
                                fontSize = when (scaled) { 0 -> 9.sp; 2 -> 14.sp; else -> 11.sp },
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
        }

        item(key = "panel_footer") {
            FooterHint(text = "面板只读取运行事件，不改变任务行为；缩放与筛选只影响本页展示。")
        }
    }
}

private fun prefixOf(kind: Kind): String = when (kind) {
    Kind.RUN -> "▶ "
    Kind.ROUND -> "◆ "
    Kind.TOOL -> "· "
    Kind.SUBAGENT -> "└ "
    Kind.RETRY -> "⟳ "
    Kind.COMPACT -> "≋ "
    Kind.TEXT -> "✎ "
    Kind.WARN -> "! "
}
