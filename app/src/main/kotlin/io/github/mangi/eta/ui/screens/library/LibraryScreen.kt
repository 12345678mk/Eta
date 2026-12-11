package io.github.mangi.eta.ui.screens.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import io.github.mangi.eta.agent.library.LibraryStore
import io.github.mangi.eta.data.model.LibraryEntry
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ScaffoldPage
import io.github.mangi.eta.ui.components.TopLayer
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 资料库：永久区与临时区分开，来源/标签可筛，条目能改能删。
 *
 * 永久区 = 专家正文、技能文档、批准过的沉淀、你自己导入的资料（进长期检索）。
 * 临时区 = 会话草稿、未批准的提议、一次性笔记（默认 7 天，到期自动清）。
 */
@Composable
internal fun LibraryScreen(
    onBack: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableStateOf(0) }
    var scopeFilter by remember { mutableStateOf("permanent") }
    var sourceFilter by remember { mutableStateOf("all") }
    var tagFilter by remember { mutableStateOf("") }
    var sortBy by remember { mutableStateOf("updated") }
    var editing by remember { mutableStateOf<LibraryEntry?>(null) }
    var expandedId by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var draftTitle by remember { mutableStateOf("") }
    var draftBody by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    val textStyle = TextStyle(fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)

    val all = remember(reload) { LibraryStore.index(context).entries }
    val permanent = all.filter { it.permanent }
    val temporary = all.filter { !it.permanent }
    val sourceOptions = remember(all) {
        listOf("all" to "全部来源") + all.map { it.source }.distinct().map { it to sourceLabel(it) }
    }
    val tagOptions = remember(all) { all.flatMap { it.tags }.distinct().take(10) }

    val visible = remember(all, scopeFilter, sourceFilter, tagFilter, sortBy) {
        val base = if (scopeFilter == "permanent") permanent else temporary
        base.filter { entry ->
            (sourceFilter == "all" || entry.source == sourceFilter) &&
                (tagFilter.isBlank() || entry.tags.any { it == tagFilter })
        }.let { list ->
            when (sortBy) {
                "title" -> list.sortedBy { it.title }
                "size" -> list.sortedByDescending { it.chars }
                else -> list.sortedByDescending { it.updatedAt }
            }
        }
    }

    ScaffoldPage(
        title = "资料库",
        onBack = onBack,
        overlay = {
            editing?.let { target ->
                LibraryEditSheet(
                    entry = target,
                    onDismiss = { editing = null },
                    onSaved = { saved ->
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                LibraryStore.putEntry(context, saved)
                            }
                            message = if (ok) "已保存「${saved.title}」" else "保存失败：文件写入被拒"
                            editing = null
                            reload += 1
                        }
                    },
                )
            }
        },
    ) {
        item(key = "library_summary") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                BasicComponent(
                    title = "永久 ${permanent.size} 条 · 临时 ${temporary.size} 条",
                    summary = "AI 每轮会自动读取资料库里的相关段落，也能用 library_search 自己查；临时资料默认 7 天后自动清。",
                    enabled = false,
                )
                BasicComponent(
                    title = if (scopeFilter == "permanent") "● 永久资料" else "○ 永久资料",
                    summary = "专家正文、技能文档、批准过的沉淀",
                    onClick = { scopeFilter = if (scopeFilter == "permanent") "temporary" else "permanent" },
                )
                BasicComponent(
                    title = if (scopeFilter == "temporary") "● 临时资料" else "○ 临时资料",
                    summary = "会话草稿、未批准的提议、一次性笔记",
                    onClick = { scopeFilter = if (scopeFilter == "temporary") "permanent" else "temporary" },
                )
                BasicComponent(
                    title = "＋ 新建一条资料",
                    summary = "自己写的内容也会被 AI 读取",
                    onClick = { creating = !creating },
                )
                BasicComponent(
                    title = "从专家与技能重新同步进库",
                    summary = "改了专家 md / 技能 SKILL.md 后点它，库里对应条目会刷新",
                    onClick = {
                        scope.launch {
                            val count = withContext(Dispatchers.IO) {
                                LibraryStore.syncFromSources(context)
                            }
                            message = if (count > 0) {
                                "已同步 $count 条专家/技能资料进库"
                            } else {
                                "没有可同步的专家或技能"
                            }
                            reload += 1
                        }
                    },
                )
            }
        }

        if (message.isNotBlank()) {
            item(key = "library_message") {
                Text(
                    text = message,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }

        if (creating) {
            item(key = "library_new") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        BasicTextField(
                            value = draftTitle,
                            onValueChange = { draftTitle = it.take(120) },
                            modifier = Modifier.padding(vertical = 6.dp),
                            textStyle = textStyle,
                            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                            decorationBox = { inner ->
                                if (draftTitle.isBlank()) {
                                    Text("标题", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                                inner()
                            },
                        )
                        BasicTextField(
                            value = draftBody,
                            onValueChange = { draftBody = it.take(60_000) },
                            modifier = Modifier.padding(vertical = 6.dp),
                            textStyle = textStyle,
                            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                            decorationBox = { inner ->
                                if (draftBody.isBlank()) {
                                    Text("正文", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                                inner()
                            },
                        )
                        BasicComponent(
                            title = "保存到永久区",
                            summary = "写入 workspace/library/entries/",
                            onClick = {
                                if (draftTitle.isBlank() || draftBody.isBlank()) return@BasicComponent
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        LibraryStore.putEntry(
                                            context,
                                            LibraryEntry(
                                                id = "user-${System.currentTimeMillis().toString(36)}",
                                                title = draftTitle.trim(),
                                                summary = draftBody.trim().take(160),
                                                source = "user",
                                                sourceId = "user",
                                                tags = listOf("手动"),
                                                chars = draftBody.trim().length,
                                                updatedAt = System.currentTimeMillis(),
                                                content = draftBody.trim(),
                                                permanent = true,
                                            ),
                                        )
                                    }
                                    draftTitle = ""
                                    draftBody = ""
                                    creating = false
                                    reload += 1
                                }
                            },
                        )
                    }
                }
            }
        }

        item(key = "library_filters") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 8.dp),
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row {
                        sourceOptions.take(5).forEach { (key, label) ->
                            val on = sourceFilter == key
                            Text(
                                text = if (on) "● $label" else "○ $label",
                                fontSize = 12.sp,
                                color = if (on) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier
                                    .padding(horizontal = 5.dp, vertical = 4.dp)
                                    .clickable { sourceFilter = key },
                            )
                        }
                    }
                    if (tagOptions.isNotEmpty()) {
                        Row {
                            tagOptions.forEach { tag ->
                                val on = tagFilter == tag
                                Text(
                                    text = if (on) "● $tag" else "○ $tag",
                                    fontSize = 12.sp,
                                    color = if (on) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier
                                        .padding(horizontal = 5.dp, vertical = 4.dp)
                                        .clickable { tagFilter = if (on) "" else tag },
                                )
                            }
                        }
                    }
                    Row {
                        listOf("updated" to "最近更新", "title" to "标题", "size" to "篇幅").forEach { (key, label) ->
                            val on = sortBy == key
                            Text(
                                text = if (on) "● $label" else "○ $label",
                                fontSize = 12.sp,
                                color = if (on) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier
                                    .padding(horizontal = 5.dp, vertical = 4.dp)
                                    .clickable { sortBy = key },
                            )
                        }
                    }
                }
            }
        }

        if (visible.isEmpty()) {
            item(key = "library_empty") {
                Text(
                    text = if (all.isEmpty()) {
                        "资料库还是空的。\n内置的专家与技能正文会在启动时自动入库。"
                    } else {
                        "这个筛选下没有条目。"
                    },
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }

        visible.forEach { entry ->
            item(key = "library_${entry.id}") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 8.dp),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(text = entry.title, fontSize = 15.sp, color = MiuixTheme.colorScheme.onSurface)
                        Text(
                            text = buildString {
                                append(sourceLabel(entry.source))
                                append(" · ").append(entry.chars).append(" 字")
                                if (entry.tags.isNotEmpty()) append(" · ").append(entry.tags.joinToString("、").take(36))
                                if (!entry.permanent) append(" · 临时")
                            },
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Row {
                            Text(
                                text = if (expandedId == entry.id) "收起" else "展开",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(horizontal = 6.dp, vertical = 6.dp)
                                    .clickable { expandedId = if (expandedId == entry.id) null else entry.id },
                            )
                            Text(
                                text = "编辑",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier
                                    .padding(horizontal = 6.dp, vertical = 6.dp)
                                    .clickable {
                                        // 列表里是索引元数据，正文是空的；先读带正文的完整条目再弹编辑。
                                        scope.launch {
                                            editing = withContext(Dispatchers.IO) {
                                                LibraryStore.readEntry(context, entry.id) ?: entry
                                            }
                                        }
                                    },
                            )
                            Text(
                                text = "删除",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier
                                    .padding(horizontal = 6.dp, vertical = 6.dp)
                                    .clickable {
                                        scope.launch {
                                            withContext(Dispatchers.IO) { LibraryStore.removeEntry(context, entry.id) }
                                            reload += 1
                                        }
                                    },
                            )
                        }
                        if (expandedId == entry.id) {
                            Text(
                                text = entry.summary.ifBlank { entry.content.take(400) },
                                fontSize = 12.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        item(key = "library_footer") {
            FooterHint(
                text = "资料库位置：workspace/library/entries/*.md，可直接用文件编辑器改；" +
                    "AI 只能提议新增，实际入库要你批准。",
            )
        }
    }
}

private fun sourceLabel(source: String): String = when (source) {
    "expert" -> "专家"
    "skill" -> "技能"
    "user" -> "我的"
    "ai" -> "AI 沉淀"
    "custom" -> "自定义"
    else -> source
}

/**
 * 资料库条目编辑抽屉。
 *
 * 以前是在列表末尾插一个 item——用户点「编辑」后看不到任何变化（得滚到最底部），
 * 观感就是「点了没反应」。现在改成底部抽屉，点了立刻弹出来，带字数与保存反馈。
 */
@Composable
private fun LibraryEditSheet(
    entry: LibraryEntry,
    onDismiss: () -> Unit,
    onSaved: (LibraryEntry) -> Unit,
) {
    var body by remember(entry.id) { mutableStateOf(entry.content) }
    TopLayer {
        GlassBottomSheet(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            progressiveBlur = false,
            title = "编辑 · ${entry.title}",
            onDismissRequest = onDismiss,
        ) { innerPadding ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
            ) {
                Text(
                    text = "${entry.sourceId} · ${body.length} 字",
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                BasicTextField(
                    value = body,
                    onValueChange = { body = it.take(60_000) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 360.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 6.dp),
                    textStyle = TextStyle(fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                )
                Row(Modifier.padding(top = 10.dp)) {
                    Text(
                        text = "保存",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .clickable {
                                onSaved(
                                    entry.copy(
                                        content = body,
                                        summary = body.trim().take(160),
                                        chars = body.trim().length,
                                        updatedAt = System.currentTimeMillis(),
                                    ),
                                )
                            },
                    )
                    Text(
                        text = "取消",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .clickable { onDismiss() },
                    )
                }
            }
        }
    }
}
