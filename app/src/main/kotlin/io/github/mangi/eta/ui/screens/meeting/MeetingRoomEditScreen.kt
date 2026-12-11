package io.github.mangi.eta.ui.screens.meeting

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.agent.expert.ExpertCatalog
import io.github.mangi.eta.agent.meeting.MeetingRoomStore
import io.github.mangi.eta.data.model.MeetingRoom
import io.github.mangi.eta.data.model.MeetingSeat
import io.github.mangi.eta.data.model.MeetingTemplateCatalog
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ScaffoldPage
import io.github.mangi.eta.ui.components.TopLayer
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 会议室配置：流程、主持人、成员（逐个配模型与参数）、增员策略、预算。
 *
 * 布局改成「成员行」：一行一个席位，左边名字 + id 副标题，右边当前模型 + 展开箭头。
 * 模型用下拉直接选，没配 Key / 已停用的模型标灰且点不动。
 * 参数（八项）走底部抽屉，不用来回跳页。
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
    var models by remember { mutableStateOf<List<MeetingModelOption>>(emptyList()) }
    var experts by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var nameText by remember { mutableStateOf("") }
    var descText by remember { mutableStateOf("") }
    var paramsSeat by remember { mutableStateOf<SeatRef?>(null) }
    // 模型下拉也必须提升到页面级：GlassBottomSheet 放在 LazyColumn 的 item 里会卡住整页滚动。
    var pickerSeat by remember { mutableStateOf<SeatRef?>(null) }
    val textStyle = TextStyle(fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)

    LaunchedEffect(roomId) {
        val loadedRoom = roomId?.let { withContext(Dispatchers.IO) { MeetingRoomStore.find(context, it) } }
        room = loadedRoom
        loaded = loadedRoom != null
        if (loadedRoom != null) {
            nameText = loadedRoom.name
            descText = loadedRoom.description
        }
        models = MeetingModelOptions.load(context)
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

    ScaffoldPage(
        title = if (roomId == null) "新建会议室" else "会议室配置",
        onBack = onBack,
        overlay = {
            paramsSeat?.let { ref ->
                val current = room ?: return@let
                val seat = ref.resolve(current) ?: return@let
                TopLayer {
                    GlassBottomSheet(
                        show = true,
                        backdrop = currentGlassOverlayBackdrop(),
                        title = "参数 · ${seat.role}",
                        onDismissRequest = { paramsSeat = null },
                    ) { innerPadding ->
                        MeetingSeatParamsEditor(
                            seat = seat,
                            contentPadding = innerPadding,
                            onChange = { changed ->
                                update { room ->
                                    when (ref) {
                                        is SeatRef.Host -> room.copy(host = changed)
                                        is SeatRef.Member -> room.copy(
                                            members = room.members.toMutableList()
                                                .also { list -> list[ref.index] = changed },
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }
            pickerSeat?.let { ref ->
                val current = room ?: return@let
                val seat = ref.resolve(current) ?: return@let
                ModelPickerSheet(
                    seat = seat,
                    models = models,
                    onDismiss = { pickerSeat = null },
                    onPick = { modelId ->
                        pickerSeat = null
                        update { room ->
                            when (ref) {
                                is SeatRef.Host -> room.copy(host = room.host.copy(modelId = modelId))
                                is SeatRef.Member -> room.copy(
                                    members = room.members.toMutableList().also { list ->
                                        list[ref.index] = list[ref.index].copy(modelId = modelId)
                                    },
                                )
                            }
                        }
                    },
                )
            }
        },
    ) {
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
            item(key = "room_stages") {
                Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    val stages = MeetingTemplateCatalog.find(current.template)?.stages.orEmpty()
                    stages.forEachIndexed { index, stage ->
                        BasicComponent(
                            title = "${index + 1}. ${stage.title}（${stage.id}）",
                            summary = buildString {
                                append(if (stage.actor == "host") "主持人" else if (stage.actor == "members") "全体成员" else "审查角色")
                                if (stage.inputs.isNotEmpty()) append(" · 依赖 ").append(stage.inputs.joinToString("、"))
                                if (stage.verification) append(" · 需带证据验收")
                            },
                            enabled = false,
                        )
                    }
                    if (stages.isEmpty()) {
                        Text(
                            "该流程模板没有阶段定义。",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
            }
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
                    SeatRow(
                        seat = current.host,
                        displayName = expertName(experts, current.host.role),
                        models = models,
                        onOpenPicker = { pickerSeat = SeatRef.Host },
                        onOpenParams = { paramsSeat = SeatRef.Host },
                    )
                }
            }

            item(key = "room_members_title") { SmallTitle("成员（${current.members.size}）") }
            current.members.forEachIndexed { index, seat ->
                item(key = "room_member_$index") {
                    Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                        SeatRow(
                            seat = seat,
                            displayName = expertName(experts, seat.role),
                            models = models,
                            onOpenPicker = { pickerSeat = SeatRef.Member(index) },
                            onOpenParams = { paramsSeat = SeatRef.Member(index) },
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
                    "未自定义的项跟随当前会话模型。标灰的模型是供应商没配 Key 或已停用，选了必然失败。",
            )
        }
    }
}

/** 角色 id → 专家中文名；查不到就退回 id，避免显示空白。 */
private fun expertName(experts: List<Pair<String, String>>, role: String): String =
    experts.firstOrNull { it.first == role }?.second?.takeIf { it.isNotBlank() } ?: role

/** 席位引用：主持人 or 第 index 位成员。 */
private sealed interface SeatRef {
    data object Host : SeatRef
    data class Member(val index: Int) : SeatRef

    fun resolve(room: MeetingRoom): MeetingSeat? = when (this) {
        is Host -> room.host
        is Member -> room.members.getOrNull(index)
    }
}

/**
 * 成员行：左边中文名 + id 副标题，右边当前模型 + 展开箭头。
 * 模型区点一下弹出下拉，直接选真实模型；不可用的标灰。
 */
@Composable
private fun SeatRow(
    seat: MeetingSeat,
    displayName: String,
    models: List<MeetingModelOption>,
    onOpenPicker: () -> Unit,
    onOpenParams: () -> Unit,
) {
    val option = models.firstOrNull { it.modelId == seat.modelId }
    val modelText = when {
        seat.modelId.isBlank() -> "跟随当前会话模型"
        option != null -> "${option.providerName} / ${option.label}"
        else -> "${seat.modelId}（不可用）"
    }
    val unusable = seat.modelId.isNotBlank() && option?.usable == false

    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = displayName,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = seat.role,
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Row(
                modifier = Modifier
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                    .clickable { onOpenPicker() }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = modelText,
                    fontSize = 13.sp,
                    color = if (unusable) {
                        MiuixTheme.colorScheme.error
                    } else {
                        MiuixTheme.colorScheme.primary
                    },
                )
                Icon(
                    imageVector = MiuixIcons.Glass.ChevronForward,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                .clickable { onOpenParams() }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "参数：思考 ${seat.params.thinking} · 上下文 ${seat.params.contextWindow ?: "跟随"} · " +
                    "工具 ${if (seat.params.tools.isEmpty()) "跟随" else seat.params.tools.size.toString() + " 个"}",
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "编辑",
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.primary,
            )
        }

    }
}

/** 模型下拉：跟随当前会话模型 + 全部模型；不可用的标灰点不动。 */
@Composable
private fun ModelPickerSheet(
    seat: MeetingSeat,
    models: List<MeetingModelOption>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    TopLayer {
        GlassBottomSheet(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            progressiveBlur = false,
            title = "选择模型 · ${seat.role}",
            onDismissRequest = onDismiss,
        ) { innerPadding ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ModelPickerRow(
                    title = "跟随当前会话模型",
                    subtitle = "不指定模型，全部成员用同一个模型",
                    usable = true,
                    selected = seat.modelId.isBlank(),
                    onClick = { onPick("") },
                )
                models.forEach { option ->
                    ModelPickerRow(
                        title = option.label,
                        subtitle = if (option.usable) {
                            option.providerName
                        } else {
                            "${option.providerName} · ${option.unusableReason}"
                        },
                        usable = option.usable,
                        selected = seat.modelId == option.modelId,
                        onClick = { onPick(option.modelId) },
                    )
                }
                if (models.isEmpty()) {
                    Text(
                        text = "没有可用模型。先去「模型供应商」添加供应商并配好 Key。",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelPickerRow(
    title: String,
    subtitle: String,
    usable: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val contentAlpha = if (usable) 1f else 0.38f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
            .background(
                if (selected) {
                    MiuixTheme.colorScheme.primary.copy(alpha = 0.10f)
                } else {
                    Color.Transparent
                },
            )
            .then(if (usable) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = if (selected) "✓ $title" else title,
                fontSize = 14.sp,
                color = MiuixTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = contentAlpha),
            )
        }
    }
}
