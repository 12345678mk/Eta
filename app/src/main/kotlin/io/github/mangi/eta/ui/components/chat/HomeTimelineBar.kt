package io.github.mangi.eta.ui.components.chat

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.agent.overlay.panel.AgentTimelineStore
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 首页迷你时间线：输入框上方一行，显示当前步骤 / 已用时 / 累计 token。
 * 运行结束或无运行时自动隐藏，不占位。
 */
@Composable
internal fun HomeTimelineBar(modifier: Modifier = Modifier) {
    val state = AgentTimelineStore.state
    var tick by remember { mutableStateOf(0L) }
    // 只在 running 时走计时；任务结束/被停止就退出循环，别一直空转刷时间。
    androidx.compose.runtime.LaunchedEffect(state.runId, state.phase) {
        if (state.phase != "running") return@LaunchedEffect
        while (AgentTimelineStore.state.phase == "running") {
            kotlinx.coroutines.delay(1000)
            tick = System.currentTimeMillis()
        }
    }
    // 卡住自愈：停滞时把当前进度写进记忆草稿，下次续跑可读
    androidx.compose.runtime.LaunchedEffect(state.runId, state.phase) {
        if (state.phase != "running") return@LaunchedEffect
        kotlinx.coroutines.delay(AgentTimelineStore.STALL_THRESHOLD_MS + 5_000)
        if (state.stalled()) {
            val summary = state.steps.takeLast(6).joinToString("；") { it.title }
            runCatching {
                io.github.mangi.eta.data.datastore.SettingsDataStore.addMemoryDraft(
                    "任务中断记录（${state.runId.take(8)}）：最近步骤 $summary",
                    "stalled",
                )
            }
        }
    }
    val tasks = io.github.mangi.eta.agent.tool.AgentTaskListStore.state
    if (tasks.items.isNotEmpty()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = tasks.done.toString() + "/" + tasks.items.size + " 项",
                fontSize = 11.sp,
                color = MiuixTheme.colorScheme.primary,
            )
            Text(
                text = "  · " + tasks.current.take(20),
                fontSize = 11.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
    if (state.phase != "running" || state.steps.isEmpty()) return

    val lastStep = state.steps.lastOrNull() ?: return
    val elapsed = ((tick.takeIf { it > 0 } ?: System.currentTimeMillis()) - lastStep.at) / 1000
    val stall = state.stalled()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (stall) "疑似卡住 · " else "进行中 · ",
            fontSize = 11.sp,
            color = if (stall) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.primary,
        )
        Text(
            text = lastStep.title.take(24) + "（" + elapsed + "s）",
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = "  · 共 " + state.steps.size + " 步",
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        if (state.totalTokens > 0) {
            Text(
                text = "  · " + state.totalTokens + " tok",
                fontSize = 11.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}
