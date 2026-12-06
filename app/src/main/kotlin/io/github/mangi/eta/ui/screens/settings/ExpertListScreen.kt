package io.github.mangi.eta.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mangi.eta.agent.expert.Expert
import io.github.mangi.eta.agent.expert.ExpertCatalog
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ScaffoldPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ExpertListScreen(
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var experts by remember { mutableStateOf<List<Expert>>(emptyList()) }
    var reloadTick by remember { mutableStateOf(0) }
    var bindToCurrent by remember { mutableStateOf(false) }

    val bound by SettingsDataStore.defaultExpertIdFlow()
        .collectAsStateWithLifecycle(initialValue = "")

    LaunchedEffect(reloadTick) {
        experts = withContext(Dispatchers.IO) { ExpertCatalog.listAll() }
    }

    fun bind(id: String) {
        scope.launch {
            val conversationId = io.github.mangi.eta.agent.expert.CurrentConversation.id
            if (bindToCurrent && !conversationId.isNullOrBlank()) {
                SettingsDataStore.bindExpertToConversation(conversationId, id)
            } else {
                SettingsDataStore.setDefaultExpertId(id)
            }
            reloadTick += 1
        }
    }

    val categories = listOf(
        "team" to "团队",
        "dev" to "开发",
        "writing" to "写作",
        "life" to "生活",
        "data" to "数据",
        "general" to "通用",
    )

    ScaffoldPage(title = "专家", onBack = onBack) {
        item(key = "expert_head") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                BasicComponent(
                    title = if (bound.isBlank()) {
                        "当前：未指定专家"
                    } else {
                        "当前：" + (experts.firstOrNull { it.id == bound }?.displayName ?: bound)
                    },
                    summary = "专家决定人设、可用工具与技能范围；对所有会话生效",
                    enabled = false,
                )
                BasicComponent(
                    title = if (bindToCurrent) "作用域：当前会话" else "作用域：全局默认",
                    summary = if (bindToCurrent) {
                        "只影响当前打开的会话；切换回全局后按默认专家"
                    } else {
                        "对所有会话生效；点它切到当前会话"
                    },
                    onClick = { bindToCurrent = !bindToCurrent },
                )
                BasicComponent(
                    title = "清除（使用默认 Agent）",
                    onClick = { bind("") },
                )
            }
        }

        categories.forEach { (key, label) ->
            val group = experts.filter { it.category == key }
            if (group.isNotEmpty()) {
                item(key = "expert_cat_$key") {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(
                            text = label,
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                group.forEach { expert ->
                    item(key = "expert_${expert.id}") {
                        Card(
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 8.dp),
                        ) {
                            BasicComponent(
                                title = expert.displayName + if (expert.id == bound) " ✓" else "",
                                summary = expert.description.ifBlank { expert.id },
                                onClick = { bind(expert.id) },
                            )
                        }
                    }
                }
            }
        }

        item(key = "expert_footer") {
            FooterHint(
                text = "自定义专家放在 workspace/experts/*.md（与 AiMini 同格式），" +
                    "工具名用 Eta 的（read_file / terminal / web_search 等）；改完回到本页刷新。",
            )
        }
    }
}
