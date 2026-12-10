package io.github.mangi.eta.ui.screens.library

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
import io.github.mangi.eta.agent.library.LibraryStore
import io.github.mangi.eta.data.model.LibraryEntry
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
 * 资料库浏览页：看得到库里有什么，能改、能删、能自己加。
 *
 * AI 也会读这个库（每轮自动注入相关段落 + `library_search` 检索），这里是你手动维护的地方。
 */
@Composable
internal fun LibraryScreen(
    onBack: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableStateOf(0) }
    var entries by remember { mutableStateOf<List<LibraryEntry>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var expandedId by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var draftTitle by remember { mutableStateOf("") }
    var draftBody by remember { mutableStateOf("") }
    val textStyle = TextStyle(fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)

    LaunchedEffect(reload) {
        entries = withContext(Dispatchers.IO) { LibraryStore.index(context).entries }
    }

    val filtered = remember(entries, query) {
        val key = query.trim().lowercase()
        if (key.isEmpty()) entries else entries.filter {
            it.title.lowercase().contains(key) || it.summary.lowercase().contains(key) ||
                it.tags.any { tag -> tag.lowercase().contains(key) }
        }
    }

    ScaffoldPage(title = "资料库", onBack = onBack) {
        item(key = "library_search") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.padding(vertical = 6.dp),
                        textStyle = textStyle,
                        cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                        decorationBox = { inner ->
                            if (query.isBlank()) {
                                Text("搜索资料（标题 / 标签 / 摘要）", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                            inner()
                        },
                    )
                    Text(
                        text = "共 ${entries.size} 条 · AI 每轮会自动读取相关段落，也能用 library_search 自己查",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }

        item(key = "library_new") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                BasicComponent(
                    title = if (creating) "取消新建" else "＋ 新建一条资料",
                    summary = "自己写的资料也会被 AI 读取",
                    onClick = { creating = !creating },
                )
                if (creating) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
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
                            title = "保存",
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

        if (filtered.isEmpty()) {
            item(key = "library_empty") {
                Text(
                    text = if (entries.isEmpty()) "资料库还是空的。\n内置的专家与技能正文会在启动时自动入库。" else "没有匹配的资料。",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }

        filtered.forEach { entry ->
            item(key = "library_${entry.id}") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 8.dp),
                ) {
                    BasicComponent(
                        title = entry.title,
                        summary = "${entry.source} · ${entry.tags.joinToString("、")} · ${entry.chars} 字" +
                            if (entry.summary.isNotBlank()) "\n${entry.summary.take(80)}" else "",
                        onClick = { expandedId = if (expandedId == entry.id) null else entry.id },
                    )
                    if (expandedId == entry.id) {
                        val full = remember(entry.id) { LibraryStore.readEntry(context, entry.id)?.content.orEmpty() }
                        Text(
                            text = full.take(4_000),
                            fontSize = 12.5.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                        BasicComponent(
                            title = "删除这条资料",
                            onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) { LibraryStore.removeEntry(context, entry.id) }
                                    reload += 1
                                }
                            },
                        )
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
