package io.github.mangi.eta.ui.components.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.agent.expert.CurrentConversation
import io.github.mangi.eta.agent.meeting.MeetingRoomStore
import io.github.mangi.eta.agent.meeting.MeetingStageStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mangi.eta.agent.expert.ExpertCatalog
import io.github.mangi.eta.agent.overlay.panel.AgentTimelineStore
import io.github.mangi.eta.data.datastore.SettingsDataStore
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 团队会话顶部成员条：显示当前团队与成员状态（待命 / 进行中 / 已完成）。
 * 单人会话不显示，不占高度。
 */
@Composable
internal fun TeamRosterStrip(modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var teamName by remember { mutableStateOf("") }
    var members by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var roomName by remember { mutableStateOf("") }
    var roomMembers by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var stageLine by remember { mutableStateOf("") }
    var tick by remember { mutableStateOf(0) }
    val stageSnapshots by MeetingStageStore.snapshots.collectAsStateWithLifecycle(initialValue = emptyMap())

    LaunchedEffect(tick) {
        // 房间优先：多角色协作已并入会议室，成员来自房间席位（不再依赖团队专家的 members）。
        val convId = CurrentConversation.id
        val bound = runCatching { SettingsDataStore.cachedDefaultExpertId() }.getOrDefault("")
        val conversationBound = runCatching {
            kotlinx.coroutines.runBlocking { SettingsDataStore.expertForConversation(convId) }
        }.getOrDefault("")
        val expert = ExpertCatalog.find(conversationBound.ifBlank { bound })
        teamName = expert?.takeIf { it.type == "team" }?.displayName.orEmpty()
        members = expert?.takeIf { it.type == "team" }
            ?.members
            ?.mapNotNull { id -> ExpertCatalog.find(id)?.let { id to it.displayName } }
            .orEmpty()
        val roomId = runCatching {
            kotlinx.coroutines.runBlocking {
                val boundRoom = SettingsDataStore.roomForConversation(convId)
                boundRoom.ifBlank { SettingsDataStore.defaultMeetingRoomFlow().first() }
            }
        }.getOrDefault("")
        val room = roomId.takeIf { it.isNotBlank() }?.let {
            runCatching { MeetingRoomStore.find(context, it) }.getOrNull()
        }
        roomName = room?.name.orEmpty()
        roomMembers = room?.members?.map { it.role to it.role }.orEmpty()
        if (roomMembers.isNotEmpty()) members = roomMembers
        kotlinx.coroutines.delay(3000)
        tick += 1
    }

    val stage = stageSnapshots[CurrentConversation.id]
    stageLine = stage?.let {
        "阶段 ${it.stageIndex}/${it.stageTotal} · ${it.stageTitle}"
    }.orEmpty()

    if (teamName.isBlank() || members.isEmpty()) {
        if (roomName.isBlank() || stageLine.isBlank()) return
    }

    val state = AgentTimelineStore.state
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        // 阶段进度条：一眼看到这场会跑到哪一步了。
        if (stage != null && stage.stageTotal > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                repeat(stage.stageTotal) { index ->
                    val done = index < stage.stageIndex - 1
                    val current = index == stage.stageIndex - 1
                    Box(
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .size(width = 22.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                when {
                                    done -> MiuixTheme.colorScheme.primary
                                    current -> MiuixTheme.colorScheme.primary.copy(alpha = 0.45f)
                                    else -> MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.25f)
                                },
                            ),
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
        if (teamName.isNotBlank()) {
            Text(
                text = teamName,
                fontSize = 11.sp,
                color = MiuixTheme.colorScheme.primary,
            )
        }
        if (roomName.isNotBlank()) {
            Text(
                text = "  房间 " + roomName,
                fontSize = 11.sp,
                color = MiuixTheme.colorScheme.primary,
            )
        }
        if (stageLine.isNotBlank()) {
            Text(
                text = "  " + stageLine,
                fontSize = 11.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        stage?.verification?.let { verdict ->
            Text(
                text = if (verdict.status == "pass") {
                    "  验收通过 · ${verdict.evidence.size} 条证据"
                } else {
                    "  验收未通过（${verdict.status}）"
                },
                fontSize = 11.sp,
                color = if (verdict.status == "pass") {
                    MiuixTheme.colorScheme.primary
                } else {
                    MiuixTheme.colorScheme.error
                },
            )
        }
            members.forEach { (id, display) ->
                val active = state.steps.any { it.title.contains(display) || it.title.contains(id) }
                Text(
                    text = "  " + (if (active) "● " else "○ ") + display,
                    fontSize = 11.sp,
                    color = if (active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}
