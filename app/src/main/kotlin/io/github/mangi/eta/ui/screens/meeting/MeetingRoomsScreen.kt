package io.github.mangi.eta.ui.screens.meeting

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.agent.meeting.MeetingRoomStore
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.model.MeetingRoom
import io.github.mangi.eta.data.model.MeetingTemplateCatalog
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ScaffoldPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 会议室列表：一页只干一件事——开一场多角色协作会。
 *
 * 每个会议室 = 主持人 + 若干成员 + 流程模板 + 预算，全部可在配置页里改。
 */
@Composable
internal fun MeetingRoomsScreen(
    onBack: () -> Unit,
    onOpenRoom: (String) -> Unit,
    onCreateRoom: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val defaultRoomId by SettingsDataStore.defaultMeetingRoomFlow()
        .collectAsStateWithLifecycle(initialValue = "")
    var reload by remember { mutableStateOf(0) }
    var rooms by remember { mutableStateOf<List<MeetingRoom>>(emptyList()) }
    var boundRoomId by remember { mutableStateOf("") }

    LaunchedEffect(reload) {
        rooms = withContext(Dispatchers.IO) { MeetingRoomStore.list(context) }
        boundRoomId = SettingsDataStore.roomForConversation(
            io.github.mangi.eta.agent.expert.CurrentConversation.id,
        )
    }

    ScaffoldPage(title = "会议室", onBack = onBack) {
        item(key = "rooms_create") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                BasicComponent(
                    title = "＋ 新建会议室",
                    summary = "选流程、挑成员、逐个配模型与参数",
                    onClick = { onCreateRoom() },
                )
            }
        }

        if (rooms.isEmpty()) {
            item(key = "rooms_empty") {
                Text(
                    text = "还没有会议室。\n新建一个：选一套流程模板，给主持人与成员分别配模型和参数。",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }

        rooms.forEach { room ->
            item(key = "room_${room.id}") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 10.dp),
                ) {
                    val template = MeetingTemplateCatalog.find(room.template)
                    BasicComponent(
                        title = room.name,
                        summary = buildString {
                            append(template?.title ?: room.template)
                            append(" · ")
                            append(room.members.size)
                            append(" 位成员")
                            if (room.description.isNotBlank()) {
                                append("\n")
                                append(room.description)
                            }
                        },
                        onClick = { onOpenRoom(room.id) },
                    )
                    BasicComponent(
                        title = "主持人：${room.host.role}",
                        summary = modelLabel(room),
                        enabled = false,
                    )
                    BasicComponent(
                        title = "预算：调用 ${room.budget.maxCalls} · token ${room.budget.maxTokens} · 并行 ${room.budget.parallel}",
                        summary = "增员策略：" + if (room.memberApproval == "auto") "允许自主增员（留审计）" else "每次增员都需你批准",
                        enabled = false,
                    )
                    BasicComponent(
                        title = if (room.id == defaultRoomId) "✓ 这是默认会议室" else "设为默认会议室",
                        summary = "默认房间会被会话里的团队会直接采用（成员与模型按房间配置）",
                        onClick = {
                            scope.launch {
                                SettingsDataStore.setDefaultMeetingRoom(room.id)
                                reload += 1
                            }
                        },
                    )
                    // 绑定当前会话：优先级高于默认房间，让不同会话跑不同的房间配置。
                    val convId = io.github.mangi.eta.agent.expert.CurrentConversation.id.orEmpty()
                    if (convId.isNotBlank()) {
                        BasicComponent(
                            title = if (boundRoomId == room.id) "✓ 已绑定当前会话" else "绑定到当前会话",
                            summary = "该会话里的团队会固定用这个房间，忽略全局默认",
                            onClick = {
                                scope.launch {
                                    val next = if (boundRoomId == room.id) "" else room.id
                                    io.github.mangi.eta.data.datastore.SettingsDataStore
                                        .bindRoomToConversation(convId, next)
                                    boundRoomId = next
                                }
                            },
                        )
                    }
                    BasicComponent(
                        title = "删除会议室",
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { MeetingRoomStore.delete(context, room.id) }
                                reload += 1
                            }
                        },
                    )
                }
            }
        }

        item(key = "rooms_footer") {
            FooterHint(
                text = "会议室配置保存在 workspace/rooms/*.json，可直接编辑；" +
                    "内置流程模板：${MeetingTemplateCatalog.ALL.joinToString("、") { it.title }}。",
            )
        }
    }
}

private fun modelLabel(room: MeetingRoom): String {
    val host = room.host.modelId.ifBlank { "跟随全局" }
    val members = room.members.map { it.modelId.ifBlank { "跟随" } }
    return if (members.isEmpty()) host else "$host · 成员：${members.joinToString(", ")}"
}
