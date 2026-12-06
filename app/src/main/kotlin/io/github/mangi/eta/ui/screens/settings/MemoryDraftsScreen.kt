package io.github.mangi.eta.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.repository.AgentMemoryRepository
import io.github.mangi.eta.data.repository.AgentMemoryWriteResult
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ScaffoldPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 记忆草稿：命中"记住/以后都"等信号或任务卡住时自动生成，等你确认后才写入正式记忆。
 */
@Composable
internal fun MemoryDraftsScreen(
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var drafts by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var tick by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf("") }

    fun reload() {
        scope.launch {
            drafts = withContext(Dispatchers.IO) { SettingsDataStore.memoryDrafts() }
        }
    }

    LaunchedEffect(tick) { reload() }

    ScaffoldPage(title = "记忆草稿", onBack = onBack) {
        if (drafts.isEmpty()) {
            item(key = "drafts_empty") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    BasicComponent(
                        title = "没有待确认的草稿",
                        summary = "说\"记住…\"或任务卡住时会自动生成",
                        enabled = false,
                    )
                }
            }
        }

        drafts.forEachIndexed { index, draft ->
            item(key = "draft_$index") {
                val ts = draft.optLong("ts")
                val source = draft.optString("source")
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 10.dp),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(
                            text = (if (source == "stalled") "任务中断草稿" else "记忆信号草稿"),
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            text = draft.optString("text"),
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        BasicComponent(
                            title = "确认写入记忆",
                            summary = "追加为 `## 草稿条目`",
                            onClick = {
                                scope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        val snapshot = AgentMemoryRepository.snapshot()
                                        val entry = "\n## 草稿条目\n" + draft.optString("text") + "\n"
                                        val result = AgentMemoryRepository.replaceAllIfRevision(
                                            snapshot.content.trimEnd() + entry,
                                            snapshot.revision,
                                        )
                                        result is AgentMemoryWriteResult.Success
                                    }
                                    if (ok) {
                                        SettingsDataStore.removeMemoryDraft(ts)
                                        message = "已写入记忆"
                                        tick += 1
                                    } else {
                                        message = "写入失败：记忆已被改动，请重试"
                                    }
                                }
                            },
                        )
                        BasicComponent(
                            title = "丢弃",
                            onClick = {
                                scope.launch {
                                    SettingsDataStore.removeMemoryDraft(ts)
                                    tick += 1
                                }
                            },
                        )
                    }
                }
            }
        }

        item(key = "drafts_footer") {
            FooterHint(text = message.ifBlank { "草稿不会自动进入提示词；确认后才会被记忆相关度挑选。" })
        }
    }
}
