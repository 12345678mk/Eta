package io.github.mangi.eta.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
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
 * 下载源：内置镜像与常用直链一览，可体检健康状态、添加自己的源。
 *
 * 体检为手动触发（不做后台常驻任务）；下载时也会顺带记录成败，
 * 连续失败的源进入冷却，冷却时长可在「限制」页调整。
 */
@Composable
internal fun DownloadSourcesScreen(
    onBack: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableStateOf(0) }
    var probing by remember { mutableStateOf(false) }
    var probeMessage by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var nameText by remember { mutableStateOf("") }
    var urlText by remember { mutableStateOf("") }
    var tagsText by remember { mutableStateOf("") }
    val textStyle = TextStyle(fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)

    val catalog = remember(reload) { DownloadSources.catalog(context) }
    val health = remember(reload) { DownloadHealth.load(context) }

    ScaffoldPage(title = "下载源", onBack = onBack) {
        item(key = "download_overview") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                BasicComponent(
                    title = "内置 ${catalog.sources.size + catalog.direct.size} 条 · 镜像 ${catalog.mirrors.size} 个 · 自定义 ${catalog.custom.size} 条",
                    summary = "download 工具只允许下载这些源覆盖的域名；GitHub 类地址会自动套用镜像并竞速。",
                    enabled = false,
                )
                BasicComponent(
                    title = if (probing) "体检中…" else "体检全部源",
                    summary = "并发探测每个源的可达性与延迟；连续失败的源会进入冷却",
                    onClick = {
                        if (probing) return@BasicComponent
                        probing = true
                        probeMessage = ""
                        scope.launch {
                            val targets = (catalog.mirrors.map { it.prefix } + catalog.all.flatMap { it.urls })
                                .mapNotNull { url ->
                                    runCatching { java.net.URI(url.replace("{raw}", "https://github.com")).host }.getOrNull()
                                        ?.let { it to url }
                                }
                                .distinctBy { it.first }
                                .map { it.second }
                            val result = withContext(Dispatchers.IO) { DownloadHealth.probe(targets) }
                            val merged = health.toMutableMap()
                            result.forEach { (url, entry) ->
                                val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return@forEach
                                val previous = merged[host]
                                merged[host] = entry.copy(
                                    failures = if (entry.ok) 0 else (previous?.failures ?: 0) + 1,
                                )
                            }
                            withContext(Dispatchers.IO) { DownloadHealth.save(context, merged) }
                            val ok = result.values.count { it.ok }
                            probeMessage = "体检完成：${result.size} 个地址，可用 $ok 个"
                            probing = false
                            reload += 1
                        }
                    },
                )
                BasicComponent(
                    title = if (adding) "取消添加" else "添加自定义源",
                    summary = "填写域名与地址模板后，该域名即可被 download 使用",
                    onClick = { adding = !adding },
                )
            }
        }

        if (adding) {
            item(key = "download_add") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        BasicTextField(
                            value = nameText,
                            onValueChange = { nameText = it },
                            modifier = Modifier.padding(vertical = 6.dp),
                            textStyle = textStyle,
                            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                            decorationBox = { inner ->
                                if (nameText.isBlank()) {
                                    Text("名称，如 我的镜像", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                                inner()
                            },
                        )
                        BasicTextField(
                            value = urlText,
                            onValueChange = { urlText = it },
                            modifier = Modifier.padding(vertical = 6.dp),
                            textStyle = textStyle,
                            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                            decorationBox = { inner ->
                                if (urlText.isBlank()) {
                                    Text("地址模板，如 https://example.com/{file}", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                                inner()
                            },
                        )
                        BasicTextField(
                            value = tagsText,
                            onValueChange = { tagsText = it },
                            modifier = Modifier.padding(vertical = 6.dp),
                            textStyle = textStyle,
                            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                            decorationBox = { inner ->
                                if (tagsText.isBlank()) {
                                    Text("标签（逗号分隔），如 mirror,tools", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                                inner()
                            },
                        )
                        BasicComponent(
                            title = "保存自定义源",
                            summary = "写入 workspace/downloads/sources.json",
                            onClick = {
                                val url = urlText.trim()
                                val id = nameText.trim().ifEmpty { url }.lowercase()
                                    .replace(Regex("[^a-z0-9._-]"), "-").trim('-').ifEmpty { "custom" }
                                if (url.isEmpty()) return@BasicComponent
                                DownloadSources.addCustom(
                                    context,
                                    DownloadSourceEntry(
                                        id = id,
                                        name = nameText.trim().ifEmpty { url },
                                        kind = "custom",
                                        tags = tagsText.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() },
                                        urls = listOf(url),
                                        priority = 15,
                                        custom = true,
                                    ),
                                )
                                nameText = ""
                                urlText = ""
                                tagsText = ""
                                adding = false
                                reload += 1
                            },
                        )
                    }
                }
            }
        }

        if (probeMessage.isNotBlank()) {
            item(key = "download_probe_result") {
                Text(
                    text = probeMessage,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }

        if (catalog.custom.isNotEmpty()) {
            item(key = "download_custom_title") { SmallTitle("自定义源") }
            catalog.custom.forEach { entry ->
                item(key = "download_custom_${entry.id}") {
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 8.dp),
                    ) {
                        BasicComponent(
                            title = entry.name,
                            summary = entry.urls.firstOrNull().orEmpty(),
                            enabled = false,
                        )
                        BasicComponent(
                            title = "删除",
                            onClick = {
                                DownloadSources.removeCustom(context, entry.id)
                                reload += 1
                            },
                        )
                    }
                }
            }
        }

        item(key = "download_mirror_title") { SmallTitle("加速镜像（${catalog.mirrors.size}）") }
        catalog.mirrors.forEach { mirror ->
            val state = health[runCatching { java.net.URI(mirror.prefix).host }.getOrNull()]
            item(key = "download_mirror_${mirror.name}") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 8.dp),
                ) {
                    BasicComponent(
                        title = mirror.name,
                        summary = when {
                            state == null -> mirror.prefix
                            state.ok -> "可用 · ${state.latencyMs}ms"
                            else -> "不可用 · ${state.failures} 次失败"
                        },
                        enabled = false,
                    )
                }
            }
        }

        item(key = "download_source_title") { SmallTitle("通用源（${catalog.sources.size}）") }
        catalog.sources.forEach { entry ->
            item(key = "download_source_${entry.id}") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 8.dp),
                ) {
                    BasicComponent(
                        title = entry.name,
                        summary = entry.tags.joinToString(" · ").ifEmpty { entry.kind },
                        enabled = false,
                    )
                }
            }
        }

        item(key = "download_direct_title") { SmallTitle("常用直链（${catalog.direct.size}）") }
        catalog.direct.forEach { entry ->
            item(key = "download_direct_${entry.id}") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 8.dp),
                ) {
                    BasicComponent(
                        title = entry.name,
                        summary = entry.tags.joinToString(" · ").ifEmpty { entry.kind },
                        enabled = false,
                    )
                }
            }
        }

        item(key = "download_footer") {
            FooterHint(
                text = "内置清单由 scripts/gen_download_sources.py 生成，可随时扩充；" +
                    "失效源会记录在 workspace/downloads/sources_health.json，冷却时长可在「限制」页调整。",
            )
        }
    }
}
