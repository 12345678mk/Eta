package io.github.mangi.eta.ui.screens.meeting

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.data.model.MeetingSeat
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 席位八项参数的编辑器（底部抽屉里的内容）。
 *
 * 八项：模型继承、思考档位、上下文窗口、人设、工具白名单、写入归属、额外请求参数、请求头。
 */
@Composable
internal fun MeetingSeatParamsEditor(
    seat: MeetingSeat,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onChange: (MeetingSeat) -> Unit,
) {
    val textStyle = TextStyle(fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurface)
    val params = seat.params

    Column(
        Modifier
            .fillMaxWidth()
            .padding(contentPadding)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // 1) 继承开关
        ParamHeader("继承")
        ChoiceRow(
            options = listOf(
                "跟随上级（当前会话模型）" to true,
                "自定义（用下面配置的）" to false,
            ),
            selected = params.inherit,
            onPick = { onChange(seat.copy(params = params.copy(inherit = it))) },
        )

        // 2) 思考档位
        ParamHeader("思考档位")
        ChoiceRow(
            options = listOf("off" to "off", "low" to "low", "medium" to "medium", "high" to "high"),
            selected = params.thinking,
            onPick = { onChange(seat.copy(params = params.copy(thinking = it))) },
        )

        // 3) 上下文窗口
        ParamHeader("上下文窗口（留空 = 跟随）")
        var contextText by remember(params.contextWindow) {
            mutableStateOf(params.contextWindow?.toString().orEmpty())
        }
        BasicTextField(
            value = contextText,
            onValueChange = { raw ->
                contextText = raw.filter { it.isDigit() }.take(7)
                onChange(seat.copy(params = params.copy(contextWindow = contextText.toIntOrNull())))
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            textStyle = textStyle,
            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
            decorationBox = { inner ->
                if (contextText.isBlank()) {
                    Text(
                        "未限制",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                inner()
            },
        )

        // 4) 人设
        ParamHeader("人设 / 系统提示（留空 = 跟随）")
        var promptText by remember(params.systemPrompt) { mutableStateOf(params.systemPrompt) }
        BasicTextField(
            value = promptText,
            onValueChange = { raw ->
                promptText = raw.take(2_000)
                onChange(seat.copy(params = params.copy(systemPrompt = promptText)))
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            textStyle = textStyle,
            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
            decorationBox = { inner ->
                if (promptText.isBlank()) {
                    Text(
                        "未设置",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                inner()
            },
        )

        // 5) 工具白名单
        ParamHeader("工具白名单（不勾 = 跟随全部）")
        ParamChipGrid(
            options = SEAT_TOOL_OPTIONS,
            selected = params.tools,
            onToggle = { tool ->
                val next = if (tool in params.tools) params.tools - tool else params.tools + tool
                onChange(seat.copy(params = params.copy(tools = next)))
            },
        )

        // 6) 写入归属
        ParamHeader("写入归属 / write_scopes（留空 = 不限制）")
        var scopeText by remember(params.writeScopes) { mutableStateOf(params.writeScopes.joinToString("\n")) }
        BasicTextField(
            value = scopeText,
            onValueChange = { raw ->
                scopeText = raw.take(1_000)
                val next = scopeText.lines()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                onChange(seat.copy(params = params.copy(writeScopes = next)))
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            textStyle = textStyle,
            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
            decorationBox = { inner ->
                if (scopeText.isBlank()) {
                    Text(
                        "每行一个路径前缀，如 docs/",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                inner()
            },
        )

        // 7) 额外请求参数
        ParamHeader("额外请求参数 JSON（留空 = 跟随）")
        var extraText by remember(params.extraBody) { mutableStateOf(params.extraBody) }
        BasicTextField(
            value = extraText,
            onValueChange = { raw ->
                extraText = raw.take(1_000)
                onChange(seat.copy(params = params.copy(extraBody = extraText)))
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            textStyle = textStyle,
            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
            decorationBox = { inner ->
                if (extraText.isBlank()) {
                    Text(
                        "如 {\"temperature\":0.2}",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                inner()
            },
        )

        // 8) 自定义请求头
        ParamHeader("自定义请求头（每行 Name: Value）")
        var headerText by remember(params.headers) {
            mutableStateOf(params.headers.joinToString("\n") { "${it.first}: ${it.second}" })
        }
        BasicTextField(
            value = headerText,
            onValueChange = { raw ->
                headerText = raw.take(1_000)
                val next = headerText.lines()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && it.contains(':') }
                    .map { line ->
                        val idx = line.indexOf(':')
                        line.substring(0, idx).trim() to line.substring(idx + 1).trim()
                    }
                onChange(seat.copy(params = params.copy(headers = next)))
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            textStyle = textStyle,
            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
            decorationBox = { inner ->
                if (headerText.isBlank()) {
                    Text(
                        "未设置",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                inner()
            },
        )
    }
}

private val SEAT_TOOL_OPTIONS = listOf(
    "read_file",
    "list_directory",
    "grep_files",
    "glob_files",
    "write_file",
    "edit_file",
    "terminal",
    "web_search",
)

@Composable
private fun ParamHeader(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    )
}

/** 一行横排的单选按钮组。 */
@Composable
private fun <T> ChoiceRow(
    options: List<Pair<String, T>>,
    selected: T,
    onPick: (T) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
    ) {
        options.forEach { (label, value) ->
            val on = value == selected
            Text(
                text = if (on) "✓ $label" else label,
                fontSize = 12.sp,
                color = if (on) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (on) {
                            MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)
                        } else {
                            MiuixTheme.colorScheme.surfaceContainer
                        },
                    )
                    .clickable { onPick(value) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

/** 可多选的工具/范围芯片组。 */
@Composable
private fun ParamChipGrid(
    options: List<String>,
    selected: List<String>,
    onToggle: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.chunked(3).forEach { row ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                row.forEach { option ->
                    val on = option in selected
                    Text(
                        text = if (on) "✓ $option" else option,
                        fontSize = 11.sp,
                        color = if (on) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(
                                if (on) {
                                    MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)
                                } else {
                                    MiuixTheme.colorScheme.surfaceContainer
                                },
                            )
                            .clickable { onToggle(option) }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}
