package io.github.mangi.eta.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.agent.model.PromptOverrides
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ScaffoldPage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 提示词分片段覆盖：展示 `files/prompts.custom/` 下的 md 文件与预览，
 * 支持生成示例片段、清缓存重载。文件可自行用文件管理器/终端编辑。
 */
@Composable
internal fun PromptOverridesScreen(
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<File>>(emptyList()) }
    var dirPath by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf("") }
    var version by remember { mutableStateOf(0) }

    fun reload() {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                PromptOverrides.ensureDirectory()
                PromptOverrides.clearCache()
                val list = PromptOverrides.listFiles()
                val composed = PromptOverrides.compose()
                Triple(list, composed, PromptOverrides.directory()?.absolutePath.orEmpty())
            }
            files = result.first
            preview = result.second
            dirPath = result.third
            version += 1
        }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) { reload() }

    ScaffoldPage(title = "提示词覆盖", onBack = onBack) {
        item(key = "override_actions") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                BasicComponent(
                    title = "目录",
                    summary = dirPath.ifBlank { "（未初始化）" },
                    enabled = false,
                )
                BasicComponent(
                    title = "重新加载",
                    summary = "共 ${files.size} 个片段，改完文件点这里生效",
                    onClick = { reload() },
                )
                BasicComponent(
                    title = "生成示例片段",
                    summary = "创建 00-identity.md（已存在则跳过）",
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                val dir = PromptOverrides.ensureDirectory() ?: return@withContext
                                val sample = File(dir, "00-identity.md")
                                if (!sample.exists()) {
                                    sample.writeText(
                                        "# 身份\n\n" +
                                            "你是我手机上的私人助手，说话直接、不绕弯子。\n" +
                                            "遇到技术问题先给可执行的步骤，再解释原因。\n",
                                    )
                                }
                                PromptOverrides.clearCache()
                            }
                            reload()
                        }
                    },
                )
            }
        }

        item(key = "override_files_title") { SmallTitle("片段（按文件名排序拼接）") }

        files.forEachIndexed { index, file ->
            item(key = "override_file_$index") {
                val content = remember(file.path, file.lastModified(), version) {
                    runCatching { file.readText().take(2000) }.getOrNull().orEmpty()
                }
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(
                            text = file.name + "  " + file.length() + "B",
                            fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            text = content.take(600).ifBlank { "（空文件）" },
                            fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        item(key = "override_combined") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(
                        text = "实际注入预览（合计 ${preview.length} 字）",
                        fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Text(
                        text = preview.take(1200).ifBlank { "（暂无内容）" },
                        fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurface,
                    )
                }
            }
            FooterHint(
                text = "片段直接拼进系统提示，改文件后下一轮请求生效；" +
                    "注入顺序：提示词片段 → 内置系统提示 → 技能。",
            )
        }
    }
}
