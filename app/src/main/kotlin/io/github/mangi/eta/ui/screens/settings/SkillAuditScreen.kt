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
import io.github.mangi.eta.agent.skill.SkillAuditLog
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ScaffoldPage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 技能审计：显示最近若干次 run 的触发结果与预算消耗。 */
@Composable
internal fun SkillAuditScreen(
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    fun reload() {
        scope.launch {
            loading = true
            entries = withContext(Dispatchers.IO) { SkillAuditLog.recent(50) }
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    val timeFormat = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }

    ScaffoldPage(title = "技能审计", onBack = onBack) {
        item(key = "audit_actions") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                BasicComponent(
                    title = "刷新",
                    summary = "共 ${entries.size} 条记录",
                    onClick = { reload() },
                )
                BasicComponent(
                    title = "清空记录",
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { SkillAuditLog.clear() }
                            reload()
                        }
                    },
                )
            }
        }

        if (entries.isEmpty()) {
            item(key = "audit_empty") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    BasicComponent(
                        title = if (loading) "加载中…" else "还没有记录",
                        summary = "发起一次对话后这里会出现触发结果",
                        enabled = false,
                    )
                }
            }
        }

        entries.forEachIndexed { index, entry ->
            item(key = "audit_$index") {
                val ts = entry.optLong("ts")
                val injected = entry.optJSONArray("injected")
                val mentions = entry.optJSONArray("mentions")
                val skipped = entry.optJSONArray("skipped")
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(
                            text = timeFormat.format(Date(ts)) + "  " + entry.optString("op"),
                            fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            text = entry.optString("prompt"),
                            fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface,
                        )
                        if (injected != null && injected.length() > 0) {
                            val text = buildString {
                                append("注入：")
                                for (i in 0 until injected.length()) {
                                    val obj = injected.optJSONObject(i) ?: continue
                                    if (i > 0) append("；")
                                    append(obj.optString("id"))
                                    append("(").append(obj.optString("mode")).append(",")
                                    append(obj.optInt("chars")).append("字)")
                                    val hits = obj.optJSONArray("hits")
                                    if (hits != null && hits.length() > 0) {
                                        append(" 命中:")
                                        for (j in 0 until hits.length()) append(hits.optString(j)).append(' ')
                                    }
                                }
                            }
                            Text(
                                text = text,
                                fontSize = 13.sp, color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        if (mentions != null && mentions.length() > 0) {
                            val text = buildString {
                                append("仅提及：")
                                for (i in 0 until mentions.length()) {
                                    val obj = mentions.optJSONObject(i) ?: continue
                                    if (i > 0) append("、")
                                    append(obj.optString("id"))
                                }
                            }
                            Text(
                                text = text,
                                fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        if (skipped != null && skipped.length() > 0) {
                            val text = buildString {
                                append("跳过：")
                                for (i in 0 until skipped.length()) {
                                    val obj = skipped.optJSONObject(i) ?: continue
                                    if (i > 0) append("、")
                                    append(obj.optString("id")).append("(").append(obj.optString("reason")).append(")")
                                }
                            }
                            Text(
                                text = text,
                                fontSize = 12.sp, color = MiuixTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }

        item(key = "audit_footer") {
            FooterHint(text = "只记录技能 id、命中词与正文长度，不保存你的完整输入。")
        }
    }
}
