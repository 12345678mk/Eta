package io.github.mangi.eta.ui.screens.settings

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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mangi.eta.data.model.LimitCatalog
import io.github.mangi.eta.data.model.LimitDefinition
import io.github.mangi.eta.data.repository.LimitsRepository
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ScaffoldPage
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 限制：所有"有明确上限"的项都在这里改。
 *
 * - 默认值与改造前的硬编码一致，不改就是原样；
 * - 每个值都有固定合法范围，越界自动钳回并提示；
 * - 高级用户可以直接编辑 `workspace/limits.json` 覆盖（文件优先级更高）。
 */
@Composable
internal fun LimitsScreen(
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val overrides by LimitsRepository.limitsFlow().collectAsStateWithLifecycle(initialValue = emptyMap())
    // AI 申请、用户批准后的会话级覆盖：只影响当前这次会话。
    val conversationId = io.github.mangi.eta.agent.expert.CurrentConversation.id.orEmpty()
    var sessionOverrides by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    LaunchedEffect(conversationId) {
        sessionOverrides = LimitsRepository.sessionOverrides(conversationId)
    }
    var editingKey by remember { mutableStateOf<String?>(null) }
    var editText by remember { mutableStateOf("") }
    val textStyle = TextStyle(fontSize = 15.sp, color = MiuixTheme.colorScheme.onSurface)

    fun beginEdit(definition: LimitDefinition, current: Int) {
        editingKey = definition.key
        editText = current.toString()
    }

    ScaffoldPage(title = "限制", onBack = onBack) {
        if (sessionOverrides.isNotEmpty()) {
            item(key = "limits_session") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    BasicComponent(
                        title = "本次会话已批准的提额（${sessionOverrides.size} 项）",
                        summary = sessionOverrides.entries.joinToString("\n") { (key, value) ->
                            val definition = LimitCatalog.find(key)
                            "${definition?.title ?: key}：$value${definition?.unit.orEmpty()}"
                        } + "\n这些只影响当前会话；点下面按钮可撤销。",
                        enabled = false,
                    )
                    BasicComponent(
                        title = "撤销本次会话的全部提额",
                        summary = "恢复成「限制」页里的值",
                        onClick = {
                            LimitsRepository.clearSessionLimits(conversationId)
                            sessionOverrides = emptyMap()
                        },
                    )
                }
            }
        }

        item(key = "limits_reset") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                BasicComponent(
                    title = "全部恢复默认",
                    summary = "把改过的项全部还原成出厂值",
                    onClick = {
                        scope.launch {
                            LimitsRepository.resetAll()
                            editingKey = null
                        }
                    },
                )
            }
        }

        LimitCatalog.groups().forEach { group ->
            item(key = "limit_group_$group") { SmallTitle(group) }
            LimitCatalog.inGroup(group).forEach { definition ->
                val sessionValue = sessionOverrides[definition.key]
                val current = sessionValue ?: overrides[definition.key] ?: definition.defaultValue
                val active = LimitCatalog.isActive(definition.key)
                val editing = editingKey == definition.key
                item(key = "limit_${definition.key}") {
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 8.dp),
                    ) {
                        BasicComponent(
                            title = definition.title,
                            summary = if (active) {
                                "${current}${definition.unit} · ${definition.summary}" +
                                    (if (sessionValue != null) "（本次会话已提额）" else "")
                            } else {
                                "${current}${definition.unit} · ${definition.summary}（对应功能尚未落地，暂不可改）"
                            },
                            onClick = { if (active && !editing) beginEdit(definition, current) },
                        )
                        if (editing) {
                            val parsed = editText.toIntOrNull()
                            val clamped = definition.clamp(parsed ?: definition.defaultValue)
                            val outOfRange = parsed != null && parsed != clamped
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                                BasicTextField(
                                    value = editText,
                                    onValueChange = { raw ->
                                        editText = raw.filter { it.isDigit() }.take(10)
                                    },
                                    modifier = Modifier.padding(vertical = 6.dp),
                                    textStyle = textStyle,
                                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                    decorationBox = { inner ->
                                        if (editText.isBlank()) {
                                            Text(
                                                text = "填一个数字",
                                                fontSize = 14.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            )
                                        }
                                        inner()
                                    },
                                )
                                Text(
                                    text = "允许范围 ${definition.minValue}–${definition.maxValue}${definition.unit}" +
                                        if (outOfRange) " · 超范围将按 ${clamped}${definition.unit} 保存" else "",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                BasicComponent(
                                    title = "保存",
                                    summary = "生效为 ${clamped}${definition.unit}",
                                    onClick = {
                                        scope.launch {
                                            LimitsRepository.setLimit(definition.key, clamped)
                                            editingKey = null
                                        }
                                    },
                                )
                                BasicComponent(
                                    title = "取消",
                                    onClick = { editingKey = null },
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "limits_footer") {
            FooterHint(
                text = "高级用户可直接编辑 workspace/limits.json 覆盖任意项（文件优先级更高）；" +
                    "改动立即生效，无需重启。结构性安全护栏（四条红线、禁止成员递归派发）不可调整。",
            )
        }
    }
}
