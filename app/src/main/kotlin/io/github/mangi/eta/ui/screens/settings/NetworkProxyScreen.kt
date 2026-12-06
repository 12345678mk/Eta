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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mangi.eta.data.model.NetworkProxySettings
import io.github.mangi.eta.data.model.NetworkProxyType
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ScaffoldPage
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 全局网络代理：HTTP / SOCKS，作用到模型、搜索、抓取与下载。 */
@Composable
internal fun NetworkProxyScreen(
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val settings by RuntimeConfigRepository.networkProxySettingsFlow()
        .collectAsStateWithLifecycle(initialValue = NetworkProxySettings())

    var hostText by remember(settings.host) { mutableStateOf(settings.host) }
    var portText by remember(settings.port) { mutableStateOf(if (settings.port > 0) settings.port.toString() else "") }
    var bypassText by remember(settings.bypass) { mutableStateOf(settings.bypass) }

    fun persist(next: NetworkProxySettings) {
        scope.launch { RuntimeConfigRepository.setNetworkProxySettings(next) }
    }

    val textStyle = TextStyle(fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)

    ScaffoldPage(title = "网络代理", onBack = onBack) {
        item(key = "proxy_type_title") { SmallTitle("类型") }
        item(key = "proxy_type") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                listOf(
                    NetworkProxyType.NONE to "不使用代理",
                    NetworkProxyType.HTTP to "HTTP 代理",
                    NetworkProxyType.SOCKS to "SOCKS5 代理",
                ).forEach { (type, label) ->
                    BasicComponent(
                        title = label,
                        summary = if (settings.type == type) "当前选择" else "",
                        onClick = { persist(settings.copy(type = type)) },
                    )
                }
            }
        }

        item(key = "proxy_addr_title") { SmallTitle("地址与端口") }
        item(key = "proxy_addr") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    BasicTextField(
                        value = hostText,
                        onValueChange = { hostText = it },
                        modifier = Modifier.padding(vertical = 6.dp),
                        textStyle = textStyle,
                        cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                        decorationBox = { inner ->
                            if (hostText.isBlank()) {
                                Text(
                                    text = "主机，如 127.0.0.1",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            inner()
                        },
                    )
                    BasicTextField(
                        value = portText,
                        onValueChange = { portText = it.filter { c -> c.isDigit() }.take(5) },
                        modifier = Modifier.padding(vertical = 6.dp),
                        textStyle = textStyle,
                        cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                        decorationBox = { inner ->
                            if (portText.isBlank()) {
                                Text(
                                    text = "端口，如 7890",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            inner()
                        },
                    )
                    BasicTextField(
                        value = bypassText,
                        onValueChange = { bypassText = it },
                        modifier = Modifier.padding(vertical = 6.dp),
                        textStyle = textStyle,
                        cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                        decorationBox = { inner ->
                            if (bypassText.isBlank()) {
                                Text(
                                    text = "直连域名后缀，逗号分隔（可留空）",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            inner()
                        },
                    )
                    BasicComponent(
                        title = "保存",
                        summary = "保存后下一次请求生效，不用重启",
                        onClick = {
                            persist(
                                settings.copy(
                                    host = hostText.trim(),
                                    port = portText.toIntOrNull() ?: 0,
                                    bypass = bypassText.trim(),
                                ),
                            )
                        },
                    )
                }
            }
            FooterHint(
                text = "代理同时作用于模型请求、网页搜索/抓取与下载；" +
                    "SOCKS5 仅支持 TCP，DNS 仍走本地解析。",
            )
        }
    }
}
