package io.github.mangi.eta.ui.components.chat

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.agent.overlay.panel.AgentTimelineStore
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeClient
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.state.buildToolsState
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.GridView
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 工具坞：常驻右侧的悬浮球，点开是半屏抽屉。
 *
 * 两个抽屉页签：
 * - 任务：运行中的步骤与状态（不再跳整页任务面板）
 * - 工具：工具能力清单与开关（不再跳整页选择面板）
 *
 * 悬浮球可拖动，位置记在本地；抽屉点外面收起。
 */
private const val DOCK_PREFS = "eta_utility_dock"
private const val KEY_OFFSET_X = "dock_offset_x"
private const val KEY_OFFSET_Y = "dock_offset_y"

@Composable
internal fun UtilityDock() {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf("tasks") }
    val dockPrefs = remember(context) { context.getSharedPreferences(DOCK_PREFS, Context.MODE_PRIVATE) }
    var offsetX by remember { mutableStateOf(dockPrefs.getFloat(KEY_OFFSET_X, 0f)) }
    var offsetY by remember { mutableStateOf(dockPrefs.getFloat(KEY_OFFSET_Y, 0f)) }
    val timeline = AgentTimelineStore.state
    val running = timeline.phase == "running" && timeline.steps.isNotEmpty()

    val screenWidth = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val screenHeight = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val ballSize = 46.dp
    val ballPx = with(LocalDensity.current) { ballSize.toPx() }
    // 拖动时把偏移限制在屏幕内，避免球被拖丢。
    val minX = -screenWidth + ballPx * 2f
    val maxX = 0f
    val minY = -screenHeight / 2f
    val maxY = screenHeight / 2f - ballPx * 2f

    Box(Modifier.fillMaxSize()) {
        if (open) {
            // 遮罩：点外面收起抽屉
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f))
                    .clickable { open = false },
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.62f)
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainerHigh),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(width = 44.dp, height = 4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f)),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        listOf("tasks" to "任务", "tools" to "工具").forEach { (key, label) ->
                            val on = tab == key
                            Text(
                                text = if (on) "● $label" else "○ $label",
                                fontSize = 14.sp,
                                color = if (on) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                                modifier = Modifier
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .clickable { tab = key },
                            )
                        }
                        Text(
                            text = "收起",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier
                                .padding(start = 12.dp)
                                .clickable { open = false },
                        )
                    }
                    Box(Modifier.height(6.dp))
                    if (tab == "tasks") {
                        TaskDockContent()
                    } else {
                        ToolDockContent(context)
                    }
                }
            }
        }

        // 悬浮球
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 8.dp)
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val nextX = (offsetX + dragAmount.x).coerceIn(minX, maxX)
                        val nextY = (offsetY + dragAmount.y).coerceIn(minY, maxY)
                        offsetX = nextX
                        offsetY = nextY
                        dockPrefs.edit()
                            .putFloat(KEY_OFFSET_X, nextX)
                            .putFloat(KEY_OFFSET_Y, nextY)
                            .apply()
                    }
                }
                .size(ballSize)
                .clip(RoundedCornerShape(23.dp))
                .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                .clickable { open = !open },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = MiuixIcons.Glass.GridView,
                    contentDescription = "工具坞",
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
                if (running) {
                    Box(
                        Modifier
                            .padding(top = 2.dp)
                            .size(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(MiuixTheme.colorScheme.primary),
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskDockContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = AgentTimelineStore.state
    if (state.steps.isEmpty()) {
        Text(
            text = "当前没有进行中的任务。\n任务开始后，这里会实时显示每一步。",
            fontSize = 13.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        return
    }
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${phaseLabel(state.phase)} · 共 ${state.steps.size} 步",
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.weight(1f),
            )
            if (state.phase == "running") {
                // 先本地停（界面立刻收手），再异步发取消。
                Text(
                    text = "停止任务",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.error,
                    modifier = Modifier
                        .clickable {
                            val runId = state.runId
                            AgentTimelineStore.markStopped()
                            if (runId.isNotBlank()) {
                                scope.launch(Dispatchers.IO) {
                                    runCatching {
                                        AgentRuntimeClient(context, AndroidAgentLogger).cancelRun(runId)
                                    }
                                }
                            }
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        state.steps.forEach { step ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = step.title,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = step.status.name,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun ToolDockContent(context: Context) {
    remember(context.applicationContext) {
        Prefs.initLocal(context)
        true
    }
    val localPrefs = remember { Prefs.localAgentPreferences() }
    var disabledTools by remember { mutableStateOf(Prefs.disabledTools(localPrefs)) }
    DisposableEffect(localPrefs) {
        val target = localPrefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
            if (key == Prefs.Keys.AGENT_DISABLED_TOOLS_JSON) {
                disabledTools = Prefs.disabledTools(changed)
            }
        }
        target.registerOnSharedPreferenceChangeListener(listener)
        onDispose { target.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val state = buildToolsState(context)
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.groups.forEach { group ->
            Text(
                text = group.title,
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            group.tools.forEach { tool ->
                val enabled = Prefs.isToolEnabledInSet(tool.id, disabledTools)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MiuixTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = tool.title,
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (enabled) "已启用" else "已关闭",
                        fontSize = 12.sp,
                        color = if (enabled) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                        modifier = Modifier
                            .padding(horizontal = 8.dp)
                            .clickable {
                                val canonical = Prefs.canonicalToolSwitchId(tool.id)
                                disabledTools = disabledTools.toMutableSet().apply {
                                    if (enabled) {
                                        remove(tool.id)
                                        remove(canonical)
                                    } else {
                                        add(canonical)
                                    }
                                }
                                Prefs.setToolEnabled(
                                    tool.id,
                                    !enabled,
                                    io.github.mangi.eta.EtaApp.serviceInstance,
                                )
                            },
                    )
                }
            }
        }
    }
}

/** 运行阶段的中文说法（别再直接暴露 done/failed 这种内部值）。 */
private fun phaseLabel(phase: String): String = when (phase) {
    "running" -> "执行中"
    "done" -> "已完成"
    "failed" -> "已失败"
    "stopped" -> "已停止"
    else -> "空闲"
}
