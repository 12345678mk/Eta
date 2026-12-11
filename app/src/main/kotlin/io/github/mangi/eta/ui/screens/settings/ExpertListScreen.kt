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
    var proposals by remember { mutableStateOf<List<org.json.JSONObject>>(emptyList()) }
    var models by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var tiers by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var overrides by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var reloadTick by remember { mutableStateOf(0) }
    var bindToCurrent by remember { mutableStateOf(false) }

    val bound by SettingsDataStore.defaultExpertIdFlow()
        .collectAsStateWithLifecycle(initialValue = "")

    LaunchedEffect(reloadTick) {
        experts = withContext(Dispatchers.IO) { ExpertCatalog.listAll() }
        proposals = withContext(Dispatchers.IO) { SettingsDataStore.expertProposals() }
        models = withContext(Dispatchers.IO) {
            runCatching {
                io.github.mangi.eta.data.repository.ProviderRepository.allProviders()
                    .filter { it.isEnabled }
                    .flatMap { provider ->
                        provider.models.filter { it.isEnabled }
                            .map { it.id to (provider.name + " / " + it.displayName) }
                    }
            }.getOrElse { emptyList() }
        }
        tiers = withContext(Dispatchers.IO) { SettingsDataStore.modelTiers() }
        overrides = withContext(Dispatchers.IO) {
            experts.associate { it.id to SettingsDataStore.expertModelOverride(it.id) }
        }
    }

    fun approveProposal(proposal: org.json.JSONObject) {
        scope.launch {
            withContext(Dispatchers.IO) {
                val dir = ExpertCatalog.ensureCustomDir() ?: return@withContext
                val name = proposal.optString("name")
                val tools = proposal.optJSONArray("tools")?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
                }.orEmpty()
                val skills = proposal.optJSONArray("skills")?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
                }.orEmpty()
                val content = buildString {
                    appendLine("---")
                    appendLine("name: " + name)
                    appendLine("displayName: " + name)
                    appendLine("description: " + proposal.optString("reason").replace("\n", " "))
                    appendLine("category: general")
                    if (tools.isNotEmpty()) appendLine("tools: [" + tools.joinToString(", ") + "]")
                    if (skills.isNotEmpty()) appendLine("skills: [" + skills.joinToString(", ") + "]")
                    appendLine("---")
                    appendLine(proposal.optString("persona"))
                }
                java.io.File(dir, name + ".md").writeText(content, Charsets.UTF_8)
            }
            SettingsDataStore.removeExpertProposal(proposal.optLong("ts"))
            reloadTick += 1
        }
    }

    fun rejectProposal(proposal: org.json.JSONObject) {
        scope.launch {
            SettingsDataStore.removeExpertProposal(proposal.optLong("ts"))
            reloadTick += 1
        }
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

    // 「团队」类专家已并入会议室：多角色协作统一到「会议室」页配置，这里不再展示，
    // 避免两套成员体系（团队专家 members vs 会议室席位）并存让人分不清。
    val categories = listOf(
        "dev" to "开发",
        "writing" to "写作",
        "life" to "生活",
        "data" to "数据",
        "general" to "通用",
    )

    ScaffoldPage(title = "专家", onBack = onBack) {
        item(key = "expert_team_notice") {
            Card(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                BasicComponent(
                    title = "多角色协作已并入「会议室」",
                    summary = "团队类专家（dev-team 等）与多成员派发，统一在 会议室 里配席位、模型与参数；" +
                        "本页只管单人专家的人设与工具。",
                    enabled = false,
                )
            }
        }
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

        if (proposals.isNotEmpty()) {
            item(key = "expert_proposals_title") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(
                        text = "待确认提议（" + proposals.size + "）",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
            }
            proposals.forEachIndexed { index, proposal ->
                item(key = "proposal_$index") {
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 8.dp),
                    ) {
                        BasicComponent(
                            title = proposal.optString("name"),
                            summary = proposal.optString("reason"),
                            enabled = false,
                        )
                        BasicComponent(
                            title = "同意并创建",
                            summary = "写入 workspace/experts/，之后可被派发",
                            onClick = { approveProposal(proposal) },
                        )
                        BasicComponent(
                            title = "拒绝",
                            onClick = { rejectProposal(proposal) },
                        )
                    }
                }
            }
        }

        item(key = "model_tiers_title") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(text = "模型档位（点击循环切换）", fontSize = 13.sp, color = MiuixTheme.colorScheme.primary)
            }
        }
        item(key = "model_tiers") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                listOf("fast" to "快档（分析/审查）", "standard" to "标准档", "strong" to "强档（实现）").forEach { (tier, label) ->
                    val current = tiers[tier].orEmpty()
                    val currentLabel = models.firstOrNull { it.first == current }?.second ?: "未设置（继承团长）"
                    BasicComponent(
                        title = label,
                        summary = currentLabel,
                        onClick = {
                            scope.launch {
                                if (models.isEmpty()) return@launch
                                val index = models.indexOfFirst { it.first == current }
                                val next = models[(index + 1).mod(models.size)]
                                SettingsDataStore.setModelTier(tier, next.first)
                                tiers = SettingsDataStore.modelTiers()
                            }
                        },
                    )
                }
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
                            val ov = overrides[expert.id].orEmpty()
                            val ovLabel = models.firstOrNull { it.first == ov }?.second ?: "跟随档位"
                            BasicComponent(
                                title = "模型",
                                summary = ovLabel,
                                onClick = {
                                    scope.launch {
                                        if (models.isEmpty()) return@launch
                                        val index = models.indexOfFirst { it.first == ov }
                                        val next = if (ov.isBlank() || index == models.lastIndex) {
                                            if (ov.isBlank()) models.first().first else ""
                                        } else {
                                            models[index + 1].first
                                        }
                                        SettingsDataStore.setExpertModelOverride(expert.id, next)
                                        overrides = overrides + (expert.id to next)
                                    }
                                },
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
