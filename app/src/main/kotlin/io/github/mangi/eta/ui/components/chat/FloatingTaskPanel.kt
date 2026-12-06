package io.github.mangi.eta.ui.components.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.agent.overlay.panel.AgentTimelineStore
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeClient
import io.github.mangi.eta.core.AndroidAgentLogger
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 任务悬浮面板：运行中在应用内悬浮显示进度，可拖动、可折叠成小胶囊。
 * 不申请系统悬浮窗权限，只在 Eta 自己的窗口内浮动。
 */
@Composable
internal fun FloatingTaskPanel() {
    val state = AgentTimelineStore.state
    if (state.phase != "running" || state.steps.isEmpty()) return

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }
    var tick by remember { mutableStateOf(0L) }

    androidx.compose.runtime.LaunchedEffect(state.runId, state.phase) {
        while (true) {
            kotlinx.coroutines.delay(1000)
            tick = System.currentTimeMillis()
        }
    }

    val last = state.steps.lastOrNull() ?: return
    val elapsed = ((tick.takeIf { it > 0 } ?: System.currentTimeMillis()) - last.at) / 1000
    val stall = state.stalled()

    Box(
        modifier = Modifier
            .padding(12.dp)
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    offsetX += dragAmount.x
                    offsetY += dragAmount.y
                }
            },
    ) {
        if (!expanded) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { expanded = true }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = (if (stall) "卡住 " else "任务 ") + last.title.take(14),
                    fontSize = 11.sp,
                    color = if (stall) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = "  " + elapsed + "s",
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .widthIn(max = 260.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                    .padding(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (stall) "疑似卡住" else "任务进行中",
                        fontSize = 13.sp,
                        color = if (stall) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.primary,
                    )
                    Text(
                        text = "  " + state.steps.size + " 步 · " + state.totalTokens + " tok",
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                state.steps.takeLast(4).forEach { step ->
                    Text(
                        text = "· " + step.title.take(24),
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Row(modifier = Modifier.padding(top = 6.dp)) {
                    Text(
                        text = "收起",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .pointerInput(Unit) { detectTapGestures { expanded = false } }
                            .padding(end = 16.dp),
                    )
                    Text(
                        text = "停止",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.error,
                        modifier = Modifier.pointerInput(Unit) {
                            detectTapGestures {
                                val runId = state.runId
                                if (runId.isNotBlank()) {
                                    scope.launch(Dispatchers.IO) {
                                        AgentRuntimeClient(context, AndroidAgentLogger).cancelRun(runId)
                                    }
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}
