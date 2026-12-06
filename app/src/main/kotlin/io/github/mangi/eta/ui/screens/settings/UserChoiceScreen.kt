package io.github.mangi.eta.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mangi.eta.agent.tool.RunFlags
import io.github.mangi.eta.agent.tool.UserChoiceBridge
import io.github.mangi.eta.data.model.UserChoiceSettings
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ScaffoldPage
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 选项交互：模型调用 ask_user 时在这里选择；页面上方是开关与超时设置。
 * 开启后模型会在拿不准的地方弹选项，而不是自行假设。
 */
@Composable
internal fun UserChoiceScreen(
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val settings by RuntimeConfigRepository.userChoiceSettingsFlow()
        .collectAsStateWithLifecycle(initialValue = UserChoiceSettings())
    var forceRefresh by remember { mutableStateOf(0) }
    val pending = UserChoiceBridge.pending
    var selected by remember(pending?.requestId) {
        mutableStateOf(pending?.remembered?.toSet() ?: emptySet())
    }
    var custom by remember(pending?.requestId) { mutableStateOf("") }

    fun persist(next: UserChoiceSettings) {
        scope.launch { RuntimeConfigRepository.setUserChoiceSettings(next) }
    }

    ScaffoldPage(title = "选项交互", onBack = onBack) {
        item(key = "choice_switch") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                BasicComponent(
                    title = if (settings.enabled) "选项交互：开" else "选项交互：关",
                    summary = if (settings.enabled) {
                        "模型在分歧处会弹选项；每次任务前可在聊天页用开关临时关闭（下一步接入）"
                    } else {
                        "关闭后 ask_user 直接返回 DISABLED，模型自行决策"
                    },
                    onClick = { persist(settings.copy(enabled = !settings.enabled)) },
                )
                BasicComponent(
                    title = "下一次任务",
                    summary = when (RunFlags.userChoiceOverride) {
                        true -> "强制启用（仅本次）"
                        false -> "强制关闭（仅本次）"
                        null -> "跟随全局设置"
                    },
                    onClick = {
                        RunFlags.userChoiceOverride = when (RunFlags.userChoiceOverride) {
                            null -> true
                            true -> false
                            false -> null
                        }
                        // 触发重组
                        forceRefresh = forceRefresh + 1
                    },
                )
                BasicComponent(
                    title = "超时策略",
                    summary = when (settings.timeoutPolicy) {
                        io.github.mangi.eta.data.model.UserChoiceTimeoutPolicy.MODEL_DECIDES ->
                            "超时后由模型自行决定"
                        io.github.mangi.eta.data.model.UserChoiceTimeoutPolicy.DEFAULT_OPTION ->
                            "超时后自动选第一个选项"
                        io.github.mangi.eta.data.model.UserChoiceTimeoutPolicy.WAIT ->
                            "超时后继续等待（翻倍一次）"
                    },
                    onClick = {
                        val next = when (settings.timeoutPolicy) {
                            io.github.mangi.eta.data.model.UserChoiceTimeoutPolicy.MODEL_DECIDES ->
                                io.github.mangi.eta.data.model.UserChoiceTimeoutPolicy.DEFAULT_OPTION
                            io.github.mangi.eta.data.model.UserChoiceTimeoutPolicy.DEFAULT_OPTION ->
                                io.github.mangi.eta.data.model.UserChoiceTimeoutPolicy.WAIT
                            io.github.mangi.eta.data.model.UserChoiceTimeoutPolicy.WAIT ->
                                io.github.mangi.eta.data.model.UserChoiceTimeoutPolicy.MODEL_DECIDES
                        }
                        persist(settings.copy(timeoutPolicy = next))
                    },
                )
                BasicComponent(
                    title = "超时时长",
                    summary = "${settings.timeoutSeconds} 秒（点击切换：60 / 120 / 300）",
                    onClick = {
                        val next = when (settings.timeoutSeconds) {
                            60 -> 120
                            120 -> 300
                            else -> 60
                        }
                        persist(settings.copy(timeoutSeconds = next))
                    },
                )
            }
        }

        item(key = "choice_pending_title") { SmallTitle("当前待决") }

        item(key = "choice_pending") {
            if (pending == null) {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    BasicComponent(
                        title = "没有待决问题",
                        summary = "模型调用 ask_user 时，这里会出现选项",
                        enabled = false,
                    )
                }
            } else {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(
                            text = pending.question,
                            fontSize = 15.sp,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        pending.options.forEach { option ->
                            val checked = option.id in selected
                            BasicComponent(
                                title = (if (checked) "☑ " else "☐ ") + option.label,
                                summary = option.detail.ifBlank {
                                    if (pending.multiSelect) "可多选" else "单选"
                                },
                                onClick = {
                                    selected = if (pending.multiSelect) {
                                        if (checked) selected - option.id else selected + option.id
                                    } else {
                                        setOf(option.id)
                                    }
                                },
                            )
                        }
                        BasicTextField(
                            value = custom,
                            onValueChange = { custom = it },
                            modifier = Modifier.padding(vertical = 8.dp),
                            textStyle = TextStyle(fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                            decorationBox = { inner ->
                                if (custom.isBlank()) {
                                    Text(
                                        text = "自定义回答（可留空）",
                                        fontSize = 13.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                inner()
                            },
                        )
                        Row {
                            BasicComponent(
                                title = "提交选择",
                                summary = "提交后模型继续执行，并记住这次选择",
                                onClick = {
                                    val chosen = selected.toList()
                                    val question = pending.question
                                    if (UserChoiceBridge.submit(chosen, custom)) {
                                        kotlinx.coroutines.runBlocking {
                                            io.github.mangi.eta.data.datastore.SettingsDataStore
                                                .recordChoiceHistory(question, chosen)
                                        }
                                        selected = emptySet()
                                        custom = ""
                                    }
                                },
                            )
                            BasicComponent(
                                title = "取消本次",
                                onClick = { UserChoiceBridge.cancelAll() },
                            )
                        }
                    }
                }
            }
            FooterHint(text = "超时或取消时模型会收到明确结果并按自己的判断继续，不会卡死任务。")
        }
    }
}
