package io.github.mangi.eta.ui.screens.settings

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.agent.tool.DownloadHealth
import io.github.mangi.eta.agent.tool.DownloadSources
import io.github.mangi.eta.data.model.DownloadSourceEntry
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
 * 下载源：逐条看得见状态、能禁用、能体检。
 *
 * 每条源都有自己的**真实探测地址**（清单里写好的小文件），体检结果按条目存，
 * 所以“可用 27 / 70”这种看不懂的数字不会再出现——每条旁边就有状态点。
 */
@Composable
internal fun DownloadSourcesScreen(
    onBack: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableStateOf(0) }
    var filter by remember { mutableStateOf("all") }   // all | ok | bad | mirror | package | direct
    var probing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var draftTitle by remember { mutableStateOf("") }
    var draftUrl by remember { mutableStateOf("") }
    var draftTags by remember { mutableStateOf("") }
    val textStyle = TextStyle(fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)

    val catalog = remember(reload) { DownloadSources.catalog(context) }
    val health = remember(reload) { DownloadHealth.load(context) }
    val disabled = remember(reload) { DownloadSources.disabledIds(context) }

    data class Row(
        val id: String,
        val name: String,
        val kind: String,
        val tags: List<String>,
        val probe: String,
        val group: String,
    )

    val rows = remember(catalog) {
        val all = buildList {
            catalog.mirrors.forEach { add(Row(it.name, it.name, "mirror", listOf("加速镜像"), it.probe, "mirror")) }
            catalog.sources.forEach { add(Row(it.id, it.name, it.kind, it.tags, it.probe, "package")) }
            catalog.direct.forEach { add(Row(it.id, it.name, it.kind, it.tags, it.probe, "direct")) }
            catalog.custom.forEach { add(Row(it.id, it.name, it.kind, it.tags, it.probe, "custom")) }
        }
        all
    }

    val okCount = rows.count { health[it.id]?.ok == true }
    val badCount = rows.count { health[it.id]?.ok == false }
    val unknownCount = rows.size - okCount - badCount
    val disabledCount = rows.count { it.id in disabled }

    val visible = remember(rows, health, disabled, filter) {
        rows.filter { row ->
            val state = health[row.id]
            when (filter) {
                "ok" -> state?.ok == true
                "bad" -> state?.ok == false
                "mirror" -> row.group == "mirror"
                "package" -> row.group == "package"
                "direct" -> row.group == "direct"
                else -> true
            }
        }
    }

    ScaffoldPage(title = "下载源", onBack = onBack) {
        item(key = "download_summary") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                BasicComponent(
                    title = "共 ${rows.size} 条 · 可用 $okCount · 不可用 $badCount · 未体检 $unknownCount · 已禁用 $disabledCount",
                    summary = "每条源都有自己的真实探测地址；download 只允许下载这些源覆盖的域名，GitHub 类地址会自动套用镜像并竞速。",
                    enabled = false,
                )
                BasicComponent(
                    title = if (probing) "体检中…" else "体检全部源",
                    summary = "并发探测每条源的真实地址；HEAD 被拒会自动回退 GET 重试",
                    onClick = {
                        if (probing) return@BasicComponent
                        probing = true
                        message = ""
                        scope.launch {
                            val items = rows.mapNotNull { row ->
                                val probe = row.probe.ifBlank { null } ?: return@mapNotNull null
                                row.id to probe
                            }
                            val result = withContext(Dispatchers.IO) { DownloadHealth.probeSources(items) }
                            val merged = health.toMutableMap()
                            result.forEach { (id, entry) ->
                                val previous = merged[id]
                                merged[id] = entry.copy(
                                    failures = if (entry.ok) 0 else (previous?.failures ?: 0) + 1,
                                )
                            }
                            withContext(Dispatchers.IO) { DownloadHealth.save(context, merged) }
                            val ok = result.values.count { it.ok }
                            message = "体检完成：${result.size} 条，可用 $ok，不可用 ${result.size - ok}"
                            probing = false
                            reload += 1
                        }
                    },
                )
                if (badCount > 0) {
                    BasicComponent(
                        title = "一键禁用全部不可用源（$badCount）",
                        summary = "禁用后 download 会直接跳过它们；禁用清单存 workspace/downloads/sources_disabled.json，可随时恢复",
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    val current = DownloadSources.disabledIds(context).toMutableSet()
                                    rows.filter { health[it.id]?.ok == false }.forEach { current += it.id }
                                    DownloadSources.setDisabled(context, "__bulk__", false)
                                    current.forEach { id ->
                                        if (id != "__bulk__") DownloadSources.setDisabled(context, id, true)
                                    }
                                }
                                reload += 1
                            }
                        },
                    )
                }
                BasicComponent(
                    title = if (creating) "取消添加" else "＋ 添加自定义源",
                    summary = "填写域名与地址模板后，该域名即可被 download 使用",
                    onClick = { creating = !creating },
                )
            }
        }

        if (message.isNotBlank()) {
            item(key = "download_message") {
                Text(
                    text = message,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }

        if (creating) {
            item(key = "download_add") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        BasicTextField(
                            value = draftTitle,
                            onValueChange = { draftTitle = it.take(80) },
                            modifier = Modifier.padding(vertical = 6.dp),
                            textStyle = textStyle,
                            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                            decorationBox = { inner ->
                                if (draftTitle.isBlank()) {
                                    Text("名称，如 我的镜像", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                                inner()
                            },
                        )
                        BasicTextField(
                            value = draftUrl,
                            onValueChange = { draftUrl = it.take(400) },
                            modifier = Modifier.padding(vertical = 6.dp),
                            textStyle = textStyle,
                            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                            decorationBox = { inner ->
                                if (draftUrl.isBlank()) {
                                    Text("地址模板，如 https://example.com/{file}", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                                inner()
                            },
                        )
                        BasicTextField(
                            value = draftTags,
                            onValueChange = { draftTags = it.take(120) },
                            modifier = Modifier.padding(vertical = 6.dp),
                            textStyle = textStyle,
                            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                            decorationBox = { inner ->
                                if (draftTags.isBlank()) {
                                    Text("标签（逗号分隔），如 mirror,tools", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                                inner()
                            },
                        )
                        BasicComponent(
                            title = "保存自定义源",
                            summary = "写入 workspace/downloads/sources.json",
                            onClick = {
                                if (draftUrl.isBlank()) return@BasicComponent
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        DownloadSources.addCustom(
                                            context,
                                            DownloadSourceEntry(
                                                id = "user-${System.currentTimeMillis().toString(36)}",
                                                name = draftTitle.trim().ifEmpty { draftUrl.trim() },
                                                kind = "custom",
                                                tags = draftTags.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() },
                                                urls = listOf(draftUrl.trim()),
                                                probe = draftUrl.trim(),
                                                priority = 15,
                                                custom = true,
                                            ),
                                        )
                                    }
                                    draftTitle = ""
                                    draftUrl = ""
                                    draftTags = ""
                                    creating = false
                                    reload += 1
                                }
                            },
                        )
                    }
                }
            }
        }

        item(key = "download_filters") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf(
                        "all" to "全部 ${rows.size}",
                        "ok" to "可用 $okCount",
                        "bad" to "不可用 $badCount",
                        "mirror" to "镜像 ${rows.count { it.group == "mirror" }}",
                        "package" to "包管理 ${rows.count { it.group == "package" }}",
                        "direct" to "直链 ${rows.count { it.group == "direct" }}",
                    ).forEach { (key, label) ->
                        val on = filter == key
                        Text(
                            text = if (on) "● $label" else "○ $label",
                            fontSize = 12.sp,
                            color = if (on) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier
                                .padding(horizontal = 6.dp)
                                .padding(vertical = 4.dp)
                                .then(
                                    Modifier.clickable {
                                        filter = key
                                    },
                                ),
                        )
                    }
                }
            }
        }

        visible.forEach { row ->
            val state = health[row.id]
            val isDisabled = row.id in disabled
            item(key = "download_${row.id}") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "●",
                            fontSize = 15.sp,
                            color = when {
                                state?.ok == true -> Color(0xFF3DD68C)
                                state?.ok == false -> Color(0xFFE05A5A)
                                else -> Color(0xFF6B7280)
                            },
                        )
                        Column(Modifier.padding(start = 10.dp).weight(1f)) {
                            Text(text = row.name, fontSize = 15.sp, color = MiuixTheme.colorScheme.onSurface)
                            Text(
                                text = buildString {
                                    append(row.tags.joinToString(" · ").ifEmpty { row.kind })
                                    when {
                                        state?.ok == true -> append(" · 可用 ${state.latencyMs}ms")
                                        state?.ok == false -> append(" · 不可用")
                                        else -> append(" · 未体检")
                                    }
                                    if (isDisabled) append(" · 已禁用")
                                },
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        Text(
                            text = if (isDisabled) "启用" else "禁用",
                            fontSize = 12.sp,
                            color = if (isDisabled) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier
                                .padding(horizontal = 8.dp)
                                .clickable {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            DownloadSources.setDisabled(context, row.id, !isDisabled)
                                        }
                                        reload += 1
                                    }
                                },
                        )
                    }
                }
            }
        }

        item(key = "download_footer") {
            FooterHint(
                text = "禁用清单：workspace/downloads/sources_disabled.json；" +
                    "体检结果：workspace/downloads/sources_health.json；" +
                    "内置清单由 scripts/gen_download_sources.py 生成，可随时扩充。",
            )
        }
    }
}
