package io.github.mangi.eta.ui.screens.meeting

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.agent.expert.ExpertCatalog
import io.github.mangi.eta.agent.meeting.MeetingRoomStore
import io.github.mangi.eta.data.model.MeetingBudget
import io.github.mangi.eta.data.model.MeetingRoom
import io.github.mangi.eta.data.model.MeetingSeat
import io.github.mangi.eta.data.model.MeetingTemplateCatalog
import io.github.mangi.eta.data.model.SeatParams
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ScaffoldPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 会议室配置：流程、主持人、成员（逐个配模型与参数）、增员策略、预算。
 *
 * 每一张席位卡右侧都有「⚙ 参数」，点开就地编辑八项参数，不用来回跳页。
 */
@Composable
internal fun MeetingRoomEditScreen(
    roomId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var room by remember { mutableStateOf<MeetingRoom?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var editingSeat by remember { mutableStateOf<String?>(null) }
    var models by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var experts by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var nameText by remember { mutableStateOf("") }
    var descText by remember { mutableStateOf("") }
    val textStyle = TextStyle(fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)

    LaunchedEffect(roomId) {
        val loadedRoom = roomId?.let { withContext(Dispatchers.IO) { MeetingRoomStore.find(context, it) } }
        room = loadedRoom
        loaded = loadedRoom != null
        if (loadedRoom != null) {
            nameText = loadedRoom.name
            descText = loadedRoom.description
        }
        models = withContext(Dispatchers.IO) {
            runCatching {
                io.github.mangi.eta.data.repository.ProviderRepository.allProviders()
                    .filter { it.isEnabled }
                    .flatMap { provider ->
                        provider.models.filter { it.isEnabled }
                            .map { it.id to (provider.name + " / " + it.displayName) }
                    }
            }.getOrDefault(emptyList())
        }
        experts = withContext(Dispatchers.IO) {
            runCatching { ExpertCatalog.listAll().map { it.id to it.displayName } }.getOrDefault(emptyList())
        }
    }

    fun update(transform: (MeetingRoom) -> MeetingRoom) {
        val current = room ?: return
        val next = transform(current)
        room = next
        scope.launch {
            withContext(Dispatchers.IO) { MeetingRoomStore.save(context, next) }
        }
    }

    ScaffoldPage(title = if (roomId == null) "新建会议室" else "会议室配置", onBack = onBack) {
        if (roomId != null && !loaded) {
            item(key = "room_load") {
                Text("载入中…", fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
        }

        if (room == null) {
            item(key = "room_new") {
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        BasicTextField(
                            value = nameText,
                            onValueChange = { nameText = it },
                            modifier = Modifier.padding(vertical = 6.dp),
                            textStyle = textStyle,
                            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                            decorationBox = { inner ->
                                if (nameText.isBlank()) {
                                    Text("会议室名称", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                                inner()
                            },
                        )
                        BasicTextField(
                            value = descText,
                            onValueChange = { descText = it },
                            modifier = Modifier.padding(vertical = 6.dp),
                            textStyle = textStyle,
                            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                            decorationBox = { inner ->
                                if (descText.isBlank()) {
                                    Text("一句话说明", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                                inner()
                            },
                        )
                    }
                }
            }
            item(key = "room_new_template") { SmallTitle("流程模板") }
            MeetingTemplateCatalog.ALL.forEach { template ->
                item(key = "room_template_${template.id}") {
                    Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                        BasicComponent(
                            title = template.title,
                            summary = "${template.description} · 至少 ${template.minParticipants} 位成员",
                            onClick = {
                                val created = MeetingRoomStore.create(
                                    context = context,
                                    name = nameText.ifBlank { template.title },
                                    templateId = template.id,
                                    host = MeetingSeat(role = "analyst"),
                                    members = listOf(
                                        MeetingSeat(role = "builder"),
                                        MeetingSeat(role = "reviewer"),
                                    ),
                                    description = descText,
                                )
                                room = created
                                nameText = created.name
                                descText = created.description
                                loaded = true
                                scope.launch {
                                    withContext(Dispatchers.IO) { MeetingRoomStore.save(context, created) }
                                }
                                onSaved()
                            },
                        )
                    }
                }
            }
        }

        room?.let { current ->
            item(key = "room_flow") { SmallTitle("流程：${MeetingTemplateCatalog.find(current.template)?.title ?: current.template}") }
            item(key = "room_budget") {
                Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    BasicComponent(
                        title = "预算",
                        summary = "调用 ${current.budget.maxCalls} · token ${current.budget.maxTokens} · 并行 ${current.budget.parallel} · 成员上限 ${current.budget.maxMembers}",
                        enabled = false,
                    )
                    BasicComponent(
                        title = "增员策略：${if (current.memberApproval == "auto") "允许自主增员" else "每次增员都需你批准"}",
                        summary = "点一下切换；自主增员会留下审计记录",
                        onClick = {
                            update {
                                it.copy(
                                    memberApproval = if (it.memberApproval == "auto") "ask" else "auto",
                                )
                            }
                        },
                    )
                }
            }

            item(key = "room_host_title") { SmallTitle("主持人") }
            item(key = "room_host") {
                Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    SeatCard(
                        seat = current.host,
                        models = models,
                        expanded = editingSeat == "host",
                        onToggle = { editingSeat = if (editingSeat == "host") null else "host" },
                        onChange = { seat -> update { it.copy(host = seat) } },
                    )
                }
            }

            item(key = "room_members_title") { SmallTitle("成员（${current.members.size}）") }
            current.members.forEachIndexed { index, seat ->
                item(key = "room_member_$index") {
                    Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                        SeatCard(
                            seat = seat,
                            models = models,
                            expanded = editingSeat == "member-$index",
                            onToggle = { editingSeat = if (editingSeat == "member-$index") null else "member-$index" },
                            onChange = { changed ->
                                update {
                                    it.copy(members = it.members.toMutableList().also { list -> list[index] = changed })
                                }
                            },
                        )
                        BasicComponent(
                            title = "移除该成员",
                            onClick = {
                                update { it.copy(members = it.members.filterIndexed { i, _ -> i != index }) }
                            },
                        )
                    }
                }
            }

            item(key = "room_add_member") { SmallTitle("添加成员") }
            experts.forEach { (id, display) ->
                item(key = "room_expert_$id") {
                    Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp)) {
                        BasicComponent(
                            title = display,
                            summary = id,
                            onClick = {
                                update {
                                    it.copy(members = it.members + MeetingSeat(role = id))
                                }
                            },
                        )
                    }
                }
            }
        }

        item(key = "room_footer") {
            FooterHint(
                text = "会议室保存在 workspace/rooms/*.json；模型与参数只影响该席位，" +
                    "未自定义的项跟随主持人或全局默认。",
            )
        }
    }
}

@Composable
private fun SeatCard(
    seat: MeetingSeat,
    models: List<Pair<String, String>>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onChange: (MeetingSeat) -> Unit,
) {
    val modelLabel = models.firstOrNull { it.first == seat.modelId }?.second ?: seat.modelId.ifBlank { "跟随全局" }
    Column {
        BasicComponent(
            title = seat.role,
            summary = "$modelLabel · 思考 ${seat.params.thinking} · 上下文 ${seat.params.contextWindow ?: "跟随"}",
            onClick = onToggle,
        )
        if (expanded) {
            MeetingSeatParamsEditor(
                seat = seat,
                models = models,
                onChange = onChange,
            )
        }
    }
}

@Composable
private fun MeetingSeatParamsEditor(
    seat: MeetingSeat,
    models: List<Pair<String, String>>,
    onChange: (MeetingSeat) -> Unit,
) {
    val textStyle = TextStyle(fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurface)
    var modelIndex by remember(seat.modelId, models) {
        mutableStateOf(models.indexOfFirst { it.first == seat.modelId }.coerceAtLeast(0))
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        // 模型选择
        Text("模型", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        models.take(6).forEachIndexed { index, (_, label) ->
            if (index == modelIndex) {
                BasicComponent(
                    title = "✓ $label",
                    summary = "当前模型",
                    onClick = {
                        onChange(seat.copy(modelId = models[index].first))
                        modelIndex = index
                    },
                )
            } else {
                BasicComponent(
                    title = label,
                    onClick = {
                        onChange(seat.copy(modelId = models[index].first))
                        modelIndex = index
                    },
                )
            }
        }

        // 思考档位
        Text("思考档位", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        listOf("off", "low", "medium", "high").forEach { level ->
            BasicComponent(
                title = "${if (seat.params.thinking == level) "✓ " else ""}$level",
                onClick = { onChange(seat.copy(params = seat.params.copy(thinking = level))) },
            )
        }

        // 上下文窗口
        var contextText by remember(seat.params.contextWindow) {
            mutableStateOf(seat.params.contextWindow?.toString().orEmpty())
        }
        BasicTextField(
            value = contextText,
            onValueChange = { raw ->
                contextText = raw.filter { it.isDigit() }.take(7)
                onChange(seat.copy(params = seat.params.copy(contextWindow = contextText.toIntOrNull())))
            },
            modifier = Modifier.padding(vertical = 4.dp),
            textStyle = textStyle,
            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
            decorationBox = { inner ->
                if (contextText.isBlank()) {
                    Text("上下文窗口（留空=跟随）", fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
                inner()
            },
        )

        // 人设
        var promptText by remember(seat.params.systemPrompt) { mutableStateOf(seat.params.systemPrompt) }
        BasicTextField(
            value = promptText,
            onValueChange = { raw ->
                promptText = raw.take(2_000)
                onChange(seat.copy(params = seat.params.copy(systemPrompt = promptText)))
            },
            modifier = Modifier.padding(vertical = 4.dp),
            textStyle = textStyle,
            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
            decorationBox = { inner ->
                if (promptText.isBlank()) {
                    Text("人设 / 系统提示（留空=跟随）", fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
                inner()
            },
        )

        // 工具白名单
        Text("工具白名单（留空=跟随）", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        listOf("read_file", "list_directory", "grep_files", "glob_files", "write_file", "edit_file", "terminal", "web_search").forEach { tool ->
            val selected = tool in seat.params.tools
            BasicComponent(
                title = "${if (selected) "✓ " else ""}$tool",
                onClick = {
                    val next = if (selected) seat.params.tools - tool else seat.params.tools + tool
                    onChange(seat.copy(params = seat.params.copy(tools = next)))
                },
            )
        }

        // 额外请求参数
        var extraText by remember(seat.params.extraBody) { mutableStateOf(seat.params.extraBody) }
        BasicTextField(
            value = extraText,
            onValueChange = { raw ->
                extraText = raw.take(1_000)
                onChange(seat.copy(params = seat.params.copy(extraBody = extraText)))
            },
            modifier = Modifier.padding(vertical = 4.dp),
            textStyle = textStyle,
            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
            decorationBox = { inner ->
                if (extraText.isBlank()) {
                    Text("额外请求参数 JSON，如 {\"temperature\":0.2}", fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
                inner()
            },
        )

        BasicComponent(
            title = if (seat.params.inherit) "当前：跟随上级（点一下改为自定义）" else "当前：自定义（点一下改为跟随）",
            onClick = {
                onChange(seat.copy(params = seat.params.copy(inherit = !seat.params.inherit)))
            },
        )
    }
}
