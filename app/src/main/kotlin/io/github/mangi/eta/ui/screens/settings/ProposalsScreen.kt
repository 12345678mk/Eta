package io.github.mangi.eta.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.agent.proposal.ProposalsStore
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ScaffoldPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 待批准中心：AI 的两类提议都在这里等用户点头。
 *
 * - 增员提议：同意后成员才真正进入会议室
 * - 资料沉淀：同意后才写进资料库
 */
@Composable
internal fun ProposalsScreen(
    onBack: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableStateOf(0) }
    var proposals by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var message by remember { mutableStateOf("") }

    LaunchedEffect(reload) {
        proposals = withContext(Dispatchers.IO) { ProposalsStore.list(context) }
    }

    ScaffoldPage(title = "待批准", onBack = onBack) {
        if (message.isNotBlank()) {
            item(key = "proposal_message") {
                Text(
                    text = message,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }

        if (proposals.isEmpty()) {
            item(key = "proposal_empty") {
                Text(
                    text = "没有待批准的提议。\nAI 想加成员或沉淀资料时会在这里出现，由你点头才生效。",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }

        proposals.forEach { proposal ->
            val type = proposal.optString("type")
            val isMember = type == ProposalsStore.TYPE_MEMBER
            val isLimit = type == ProposalsStore.TYPE_LIMIT_REQUEST
            item(key = "proposal_${proposal.optLong("ts")}") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 10.dp),
                ) {
                    BasicComponent(
                        title = when {
                            isMember -> "新增成员：${proposal.optString("name")}"
                            isLimit -> "提高上限：${proposal.optString("title")}"
                            else -> "沉淀资料：${proposal.optString("title")}"
                        },
                        summary = when {
                            isMember -> "会议室 ${proposal.optString("roomId")} · 工具 ${proposal.optJSONArray("tools")?.length() ?: 0} 项" +
                                "\n理由：${proposal.optString("reason")}"
                            isLimit -> "本次会话：${proposal.optInt("current")}${proposal.optString("unit")} → " +
                                "${proposal.optInt("value")}${proposal.optString("unit")}（${proposal.optString("key")}）" +
                                "\n理由：${proposal.optString("reason")}"
                            else -> "理由：${proposal.optString("reason")}" +
                                "\n${proposal.optString("content").take(120)}"
                        },
                        enabled = false,
                    )
                    BasicComponent(
                        title = "同意并生效",
                        summary = when {
                            isMember -> "成员入席并可被派发"
                            isLimit -> "本次会话立刻按新上限执行，其它会话不受影响"
                            else -> "写入资料库，之后任何会话可检索"
                        },
                        onClick = {
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    ProposalsStore.approve(context, proposal)
                                }
                                withContext(Dispatchers.IO) {
                                    ProposalsStore.remove(context, proposal.optLong("ts"))
                                }
                                message = result
                                reload += 1
                            }
                        },
                    )
                    BasicComponent(
                        title = "拒绝",
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    ProposalsStore.remove(context, proposal.optLong("ts"))
                                }
                                reload += 1
                            }
                        },
                    )
                }
            }
        }

        item(key = "proposal_footer") {
            FooterHint(
                text = "AI 不能自己把人塞进会议室、也不能自己往资料库里写东西——它只能提议，这里点头才生效。",
            )
        }
    }
}
