package io.github.mangi.eta.agent.runtime

import android.content.Context
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.cleanup.WorkspaceFileSnapshot
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityKeeper
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import io.github.mangi.eta.agent.model.AgentConversationCodec
import io.github.mangi.eta.agent.model.catalog.AgentConversationToolCatalog
import io.github.mangi.eta.agent.tool.chat.ConversationHistoryTool
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.agent.model.provider.AgentModelExecutionException
import io.github.mangi.eta.agent.model.provider.AgentModelFailure
import io.github.mangi.eta.agent.model.provider.AgentHttpClient
import io.github.mangi.eta.agent.imagegen.ImageGenToolCatalog
import io.github.mangi.eta.agent.imagegen.ImageGenToolExecutor
import io.github.mangi.eta.agent.meeting.MeetingRuntimeBridge
import io.github.mangi.eta.agent.memory.AgentMemoryContext
import io.github.mangi.eta.agent.memory.AgentMemoryContextBuilder
import io.github.mangi.eta.agent.memory.ConversationMemoryPins
import io.github.mangi.eta.agent.roleplay.CharacterMemoryTools
import io.github.mangi.eta.agent.roleplay.RoleplayRunContext
import io.github.mangi.eta.agent.scheduler.ScheduledTaskRunContext
import io.github.mangi.eta.agent.scheduler.ScheduledTaskToolCatalog
import io.github.mangi.eta.agent.scheduler.ScheduledTaskToolExecutor
import io.github.mangi.eta.agent.subagent.AgentSubagentToolCatalog
import io.github.mangi.eta.agent.subagent.SubagentExecutor
import io.github.mangi.eta.agent.subagent.TeamStageStore
import io.github.mangi.eta.agent.mcp.McpRunSnapshot
import io.github.mangi.eta.agent.mcp.McpToolExecutor
import io.github.mangi.eta.agent.mcp.RoutingToolExecutor
import io.github.mangi.eta.agent.overlay.AgentOverlayVisibilityPolicy
import io.github.mangi.eta.agent.skill.SkillCompatibilityChecker
import io.github.mangi.eta.agent.skill.SkillAuditLog
import io.github.mangi.eta.agent.skill.SkillContext
import io.github.mangi.eta.agent.skill.SkillTriggerEngine
import io.github.mangi.eta.agent.skill.SkillRuntime
import io.github.mangi.eta.agent.skill.PublicGitHubSkillSource
import io.github.mangi.eta.agent.tool.AgentLocalTools
import io.github.mangi.eta.agent.tool.AgentToolRequirements
import io.github.mangi.eta.agent.tool.AgentToolCapabilities
import io.github.mangi.eta.agent.tool.PendingSkillConflictCapabilityParser
import io.github.mangi.eta.agent.tool.ToolExecutionDecision
import io.github.mangi.eta.agent.voice.EtaAssistantOverlayService
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.data.repository.AgentMemoryRepository
import io.github.mangi.eta.data.repository.ImageGenSettingsRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import io.github.mangi.eta.agent.runtime.archive.AgentExternalArchivePayload
import io.github.mangi.eta.agent.runtime.archive.AgentRunArchiveStore
import io.github.mangi.eta.agent.runtime.archive.AgentRunCheckpointRecorder
import io.github.mangi.eta.agent.runtime.archive.AgentRunCheckpointStore
import io.github.mangi.eta.agent.runtime.archive.recoveryProjection
import io.github.mangi.eta.agent.runtime.ipc.AgentEvent
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeWire
import io.github.mangi.eta.agent.runtime.ipc.AgentUiHandoffPayload

/**
 * 单次 Runtime run 的阻塞执行器。
 *
 * 它只拥有模型、工具和终态提交，不持有 Service、Messenger、Compose 或 WindowManager 状态。
 * 所有外部副作用都通过窄回调交回宿主。
 */
internal class AgentRuntimeRunExecutor(
    context: Context,
    private val currentPermissions: () -> AgentRuntimePolicy.Permissions,
    private val snapshotRequest: (AgentRuntimeWire.RunRequest) -> AgentRuntimeWire.RunRequest,
    private val guiControl: GuiControlCoordinator,
    private val onAcceptedEvent: (AgentEvent, EntrySurfaceGuard?) -> Unit,
    private val persistArtifacts: (
        AgentRuntimeWire.RunRequest,
        AgentRuntimeWire.RunResult,
        List<AgentEvent>,
    ) -> Unit,
) {
    data class Outcome(
        val result: AgentRuntimeWire.RunResult,
        val entrySurfaceGuard: EntrySurfaceGuard?,
        val completedRequest: AgentRuntimeWire.RunRequest? = null,
        val response: AgentModelClient.ModelResponse.Text? = null,
        val shouldUpdateHost: Boolean,
    )

    private val appContext = context.applicationContext

    fun execute(
        session: AgentRuntimeSession,
        request: AgentRuntimeWire.RunRequest,
    ): Outcome {
        val runController = session.controller
        val archivedEvents = AgentRunArchiveStore.createEventBuffer(request.handoff)
        var entrySurfaceGuard: EntrySurfaceGuard? = null
        var toolExecutor: AutoCloseable? = null
        var toolsBinding: AgentRunController.ResourceBinding? = null
        var guiRun: GuiControlCoordinator.RunControl? = null
        var browserBinding: AutoCloseable? = null
        var response: AgentModelClient.ModelResponse.Text? = null
        var cancelled = false
        var checkpointRecorder: AgentRunCheckpointRecorder? = null
        val timing = AgentRunTiming(AndroidAgentLogger)

        // 失败清理需要在 try 外拿到会话 id。
        var memoryConversationId: String? = null
        val result = try {
            val contextWindow = request.config.knownContextWindow
            checkpointRecorder = AgentRunCheckpointRecorder.create(appContext, request)
            entrySurfaceGuard = EntrySurfaceGuard.from(
                handoff = request.handoff,
                logger = AndroidAgentLogger,
                etaVoiceSurfaceDismissal = {
                    EtaAssistantOverlayService.dismissForForegroundOperation(appContext)
                },
            )
            val skillIndexService = SkillRuntime.createIndexService(appContext)
            val skillLoader = SkillRuntime.createLoader(appContext)
            val skillResourceReader = SkillRuntime.createResourceReader(appContext)
            val skillPackageInstaller = SkillRuntime.createPackageInstaller(appContext)
            val githubSkillSource = PublicGitHubSkillSource(
                cacheRoot = appContext.cacheDir,
                baseClient = AgentHttpClient.client,
            )
            val availableSkills = skillIndexService.listInstalledSkills()
                .filter { SkillCompatibilityChecker.evaluate(it).available }
            // 专家：全局默认专家决定人设、工具白名单与可用技能集合
            val boundConversationId = request.handoff
                ?.takeIf { it.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE }
                ?.payload
                ?.takeIf { it.isNotBlank() }
            val boundExpertId = runCatching {
                runBlocking { SettingsDataStore.expertForConversation(boundConversationId) }
            }.getOrDefault("")
            val activeExpert = io.github.mangi.eta.agent.expert.ExpertCatalog.find(
                boundExpertId.ifBlank { SettingsDataStore.cachedDefaultExpertId() },
            )
            // 当前生效的会议室：会话绑定的房间优先，其次全局默认房间。
            val meetingRoom = MeetingRuntimeBridge.currentRoom(appContext, boundConversationId)
            val currentModelLabel = request.config.modelDisplayName.ifBlank { request.config.model }
            // @点名：用户在本轮消息里 @了房间成员时，提示团长优先派给这些人。
            val mentionedMembers = meetingRoom?.members.orEmpty()
                .filter { member -> request.prompt.contains("@${member.role}", ignoreCase = true) }
                .map { it.role }
                .distinct()
            // 团队来源有两种：绑定团队专家，或设了默认会议室——两者都启用团队机制。
            val isTeamSession = activeExpert?.type == "team" || meetingRoom != null
            // 预算优先级：房间自己定值 > 专家自带 > 「限制」页（含 AI 申请、用户批准后的会话级覆盖）。
            val teamBudgetTokens = meetingRoom?.budget?.maxTokens?.takeIf { it > 0 }
                ?: (activeExpert?.budgetTokens ?: 0).takeIf { it > 0 }
                ?: io.github.mangi.eta.data.repository.LimitsRepository.limit(
                    io.github.mangi.eta.data.model.LimitCatalog.ROOM_MAX_TOKENS,
                    boundConversationId,
                )
            val teamMaxMemberCalls = meetingRoom?.budget?.maxCalls?.takeIf { it > 0 }
                ?: (activeExpert?.maxMemberCalls ?: 0).takeIf { it > 0 }
                ?: io.github.mangi.eta.data.repository.LimitsRepository.limit(
                    io.github.mangi.eta.data.model.LimitCatalog.ROOM_MAX_CALLS,
                    boundConversationId,
                )
            var teamTokensUsed = 0
            var teamMemberCalls = 0
            var teamBudgetExceeded = false
            var teamHasDelegated = false
            val scopedSkills = activeExpert
                ?.takeIf { it.skills.isNotEmpty() }
                ?.let { expert -> availableSkills.filter { it.id in expert.skills } }
                ?: availableSkills
            // 触发引擎：按本轮输入与近期上下文挑选需要直灌正文的技能；失败时退回纯索引。
            val triggerSelection = runCatching {
                SkillTriggerEngine.select(
                    userPrompt = request.prompt,
                    recentContext = request.history.takeLast(6)
                        .filter { it.role == "user" || it.role == "assistant" }
                        .joinToString("\n") { it.content.take(400) },
                    skills = scopedSkills,
                    loadBody = { entry -> skillLoader.load(entry, "trigger") },
                )
            }.getOrElse { SkillTriggerEngine.Selection() }
            val skillContext = SkillContext(
                installedSkills = scopedSkills,
                injections = triggerSelection.injections,
                mentions = triggerSelection.mentions,
            )
            // 审计：记录本次触发了哪些技能，供设置页查看（不阻断主流程）。
            runCatching {
                SkillAuditLog.record(
                    runId = request.runId,
                    operation = request.operation,
                    prompt = request.prompt,
                    selection = triggerSelection,
                )
            }
            val memoryEnabled = runBlocking { AgentMemoryRepository.isEnabled() }
            runBlocking { runCatching { SettingsDataStore.userChoiceSettings() } }
            // 记忆信号：用户明确要求记住时，生成待确认草稿（不直接入库）
            if (MEMORY_SIGNAL.containsMatchIn(request.prompt)) {
                runBlocking {
                    runCatching {
                        SettingsDataStore.addMemoryDraft(request.prompt.trim(), "signal")
                    }
                }
            }
            runCatching {
                val base = SettingsDataStore.cachedUserChoiceSettings().enabled
                val override = io.github.mangi.eta.agent.tool.RunFlags.consumeUserChoiceOverride()
                io.github.mangi.eta.agent.tool.RunFlags.userChoiceEffective = override ?: base
            }
            val uiPayload = request.handoff
                ?.takeIf { it.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE }
                ?.let { AgentUiHandoffPayload.from(it.payload) }
            val scheduledRunContext = request.handoff
                ?.takeIf { it.source == AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE }
                ?.let { AgentExternalArchivePayload.from(it.payload)?.adapterPayload }
                ?.let(ScheduledTaskRunContext::fromAdapterPayload)
            val conversationId = uiPayload?.conversationId
                ?.takeIf { it.isNotBlank() }
            memoryConversationId = conversationId
            val roleplayContext = conversationId?.let { id ->
                runBlocking { RoleplayRunContext.resolve(appContext, id, contextWindow, memoryEnabled) }
            }
            if (request.operation == AgentRuntimeWire.OP_REWRITE_REPLY) {
                require(roleplayContext != null) {
                    AppStrings.get(R.string.runtime_err_rewrite_roleplay_only, "只有角色会话可以改写角色回复")
                }
                val target = request.rewriteTargetMessageId?.takeIf { it.isNotBlank() && it.length <= 256 }
                    ?: throw IllegalArgumentException(
                        AppStrings.get(R.string.runtime_err_rewrite_target_missing, "缺少有效的角色回复目标")
                    )
                require(runBlocking {
                    EtaDatabase.get(appContext).conversationDao().hasAssistantMessage(conversationId, target)
                }) {
                    AppStrings.get(
                        R.string.runtime_err_rewrite_target_not_found,
                        "角色回复目标不存在或不属于当前会话",
                    )
                }
            }
            val characterMemoryTools = roleplayContext?.let { roleplay ->
                CharacterMemoryTools(appContext, roleplay.characterId) {
                    runBlocking { AgentMemoryRepository.isEnabled() }
                }
            }
            val memoryContext = if (memoryEnabled) {
                runCatching {
                    ConversationMemoryPins.contextFor(
                        conversationId = conversationId,
                        snapshot = AgentMemoryRepository.snapshot(),
                        contextWindow = request.config.contextWindow,
                        query = (request.prompt + "\n" +
                            request.history.takeLast(3).joinToString("\n") { it.content.take(200) }).trim(),
                    )
                }.getOrElse { throwable ->
                    AndroidAgentLogger.warnThrottled("agent_memory_context_failed") {
                        "Agent memory context unavailable: type=${throwable.safeLogType()}"
                    }
                    AgentMemoryContextBuilder.empty(request.config.contextWindow)
                }
            } else {
                AgentMemoryContext.DISABLED
            }
            if (request.config.terminalTools || request.config.deviceDirectTools) {
                // 启动探测由 App 拥有；模型首轮等待其结果，并在历史曾授权但临时未就绪时自动复检。
                runController.throwIfCancelled()
                io.github.mangi.eta.agent.device.RootAccess.awaitOrRetryIfPreviouslyGranted(appContext)
            }
            val pendingSkillConflict = PendingSkillConflictCapabilityParser.parse(request.history)
            val mcpSnapshot = if (scheduledRunContext?.capabilities?.mcpTools == false) {
                McpRunSnapshot.EMPTY
            } else {
                runBlocking {
                    runCatching { McpRunSnapshot.load() }.getOrElse { throwable ->
                        AndroidAgentLogger.warnThrottled("agent_mcp_snapshot_failed") {
                            "MCP tool snapshot unavailable: type=${throwable.safeLogType()}"
                        }
                        McpRunSnapshot.EMPTY
                    }
                }
            }
            val mcpTools = JSONArray().also(mcpSnapshot::appendModelTools)
            val browserKey = AgentConversationIdentity.fromHandoff(request.handoff, request.runId)
            browserBinding = BrowserSessionRegistry.acquireRun(browserKey, request.runId)
            // 团队阶段协议：一轮普通对话开始时清空阶段账本，避免上一轮阶段串味；非团队专家不受影响。
            if (isTeamSession && request.operation == AgentRuntimeWire.OP_CHAT) {
                TeamStageStore.beginTurn(browserKey)
            }
            guiRun = guiControl.openRun(request.runId, runController) { status ->
                acceptEvent(
                    session, AgentEvent.GuiControlChanged(status), archivedEvents,
                    entrySurfaceGuard, checkpointRecorder,
                )
            }
            val executor = AgentLocalTools(
                context = appContext,
                logger = AndroidAgentLogger,
                browserRunId = request.runId,
                meetingConversationKey = conversationId.orEmpty(),
                browserSession = BrowserSessionRegistry.get(browserKey),
                guiControl = guiRun,
                imageBudgetProvider = {
                    io.github.mangi.eta.agent.media.ModelImageBudget.forProviderType(request.config.providerType)
                },
                browserToolsEnabled = {
                    request.config.browserTools && currentPermissions().browserTools
                },
                terminalToolsEnabled = {
                    request.config.terminalTools && currentPermissions().terminalTools
                },
                deviceDirectToolsEnabled = {
                    request.config.deviceDirectTools && currentPermissions().deviceDirectTools
                },
                deviceSensitiveReadToolsEnabled = {
                    request.config.deviceSensitiveReadTools &&
                        currentPermissions().deviceSensitiveReadTools
                },
                deviceSensitiveActionToolsEnabled = {
                    request.config.deviceSensitiveActionTools &&
                        currentPermissions().deviceSensitiveActionTools
                },
                memoryToolsEnabled = {
                    runBlocking { AgentMemoryRepository.isEnabled() }
                },
                memoryWritable = roleplayContext == null,
                screenshotExcludedPackages = {
                    entrySurfaceGuard?.consumeScreenshotExcludedPackages().orEmpty()
                },
                beforeToolExecution = { toolName ->
                    val requiresAccessibility =
                        AgentToolRequirements.requiresAccessibility(toolName)
                    if (
                        !requiresAccessibility &&
                        !AgentOverlayVisibilityPolicy.requiresEntrySurfaceDismissal(toolName)
                    ) {
                        ToolExecutionDecision.Allow
                    } else {
                        val accessibility = if (requiresAccessibility) {
                            AgentAccessibilityKeeper.ensureEnabledForGuiOperation(appContext)
                        } else {
                            null
                        }
                        when {
                            accessibility != null && !accessibility.available ->
                                ToolExecutionDecision.Reject(
                                    code = accessibility.code,
                                    message = accessibility.message,
                                )
                            entrySurfaceGuard?.dismissOnce() == false ->
                                ToolExecutionDecision.Reject(
                                    code = "ENTRY_SURFACE_NOT_READY",
                                    message = "入口窗口关闭未完成；本次工具未执行，请勿在当前任务中重复调用",
                                )
                            else -> ToolExecutionDecision.Allow
                        }
                    }
                },
                skillIndexService = skillIndexService,
                skillLoader = skillLoader,
                skillResourceReader = skillResourceReader,
                githubSkillSource = githubSkillSource,
                skillPackageInstaller = skillPackageInstaller,
                runAvailableSkillIds = skillContext.installedSkills.mapTo(mutableSetOf()) { it.id },
                pendingSkillConflict = pendingSkillConflict,
                virtualDisplayEnabled = { currentPermissions().virtualDisplay },
            )
            val routingExecutor = RoutingToolExecutor(
                local = executor,
                mcp = McpToolExecutor(mcpSnapshot),
            )
            toolExecutor = routingExecutor
            toolsBinding = runController.register(routingExecutor::close)
            timing.preparationFinished(skillContext.installedSkills.size)
            // 手动压缩复用主会话工具目录以保持 Provider 前缀缓存，必须暴露与 OP_CHAT 一致的 conversation_history。
            val historyTool = if (supportsHistoryTool(request.operation)) {
                val id = conversationId
                if (id != null) {
                    ConversationHistoryTool {
                        val checkpoint = runBlocking { EtaDatabase.get(appContext).conversationDao().contextCheckpoint(id) }
                        val journal = AgentConversationCodec.decodeTranscript(checkpoint?.journalJson)
                            .ifEmpty { AgentConversationCodec.decodeTranscript(checkpoint?.historyJson) }
                        journal + session.transcript
                    }
                } else {
                    val baseHistory = request.history + listOfNotNull(
                        request.prompt.takeIf { it.isNotBlank() || request.images.isNotEmpty() }?.let { prompt ->
                            AgentModelClient.buildUserHistoryMessage(prompt, request.images)
                                .copy(messageId = "user-${request.runId}")
                        },
                    )
                    ConversationHistoryTool { baseHistory + session.transcript }
                }
            } else null
            val subagentAllowed = {
                request.config.subagentTools && currentPermissions().subagentTools
            }
            val subagentExecutor = SubagentExecutor(
                conversationKey = browserKey,
                parentController = runController,
                configProvider = {
                    val rawSubagentConfig = runBlocking {
                        RuntimeConfigRepository.subagentRuntimeConfig(request.config)
                    }
                    AgentRuntimePolicy.constrain(rawSubagentConfig, currentPermissions())
                },
                configOverrideProvider = { type ->
                    // 会议室模式：席位配了模型就用它；没配就跟随**当前会话模型**（所有人一致）。
                    // 不再回落到 fast/standard/strong 档位——那会让同一轮出现好几种模型、其中几个直接 401。
                    val seat = MeetingRuntimeBridge.seatFor(meetingRoom, type)
                    val resolved = when {
                        seat != null && seat.modelId.isNotBlank() ->
                            MeetingRuntimeBridge.configForSeat(appContext, seat)
                        meetingRoom != null -> request.config
                        else -> io.github.mangi.eta.agent.expert.ExpertModelResolver.configFor(type, request.config)
                    }
                    resolved?.let { AgentRuntimePolicy.constrain(it, currentPermissions()) }
                },
                capabilitiesProvider = { AgentToolCapabilities.capture(appContext) },
                seatTools = { role ->
                    meetingRoom?.members?.firstOrNull { it.role == role }?.params?.tools?.takeIf { it.isNotEmpty() }
                },
                seatWriteScopes = { role ->
                    meetingRoom?.members?.firstOrNull { it.role == role }?.params?.writeScopes?.takeIf { it.isNotEmpty() }
                },
                baseToolExecutor = routingExecutor,
                skillContext = skillContext,
                memoryContext = memoryContext,
                mcpTools = mcpTools,
                executionContext = executor.terminalExecutionContext,
                onProgress = { progressEvent ->
                    acceptEvent(
                        session,
                        progressEvent,
                        archivedEvents,
                        entrySurfaceGuard,
                        checkpointRecorder,
                    )
                },
            )
            val scheduledToolExecutor = ScheduledTaskToolExecutor(
                context = appContext,
                activeRunContext = scheduledRunContext,
            )
            val imageGenEnabled = runBlocking {
                runCatching { ImageGenSettingsRepository.settings().enabled }.getOrDefault(false)
            } && Prefs.isToolEnabled(ImageGenToolCatalog.TOOL_NAME) &&
                request.operation == AgentRuntimeWire.OP_CHAT
            val isVoiceOverlay = request.handoff?.source == AgentRuntimeWire.ETA_VOICE_HANDOFF_SOURCE
            val imageGenToolExecutor = ImageGenToolExecutor(
                context = appContext,
                conversationId = conversationId,
                sessionKey = conversationId ?: request.effectiveModelSessionId,
                currentTurnUserImages = {
                    // 助手浮层自动采集的屏幕截图不属于用户授权附件，避免误传给第三方生图服务。
                    if (isVoiceOverlay) emptyList()
                    else request.images.filterNot { it.preserveOriginal }
                },
                runController = runController,
            )
            val runTools = buildRunTools(
                mcpTools = mcpTools,
                subagentAllowed = subagentAllowed(),
                includeHistoryTool = historyTool != null,
                includeCharacterMemoryTools = characterMemoryTools != null && memoryEnabled,
                includeScheduledManageTool = scheduledRunContext == null &&
                    supportsHistoryTool(request.operation),
                includeScheduledSelfRunTools = scheduledRunContext != null,
                includeImageGenTool = imageGenEnabled,
            )
            val scheduledToolFilter: ((JSONArray) -> JSONArray)? =
                if (scheduledRunContext != null && !scheduledRunContext.capabilities.guiTools) {
                    { sourceTools ->
                        JSONArray().also { filtered ->
                            for (index in 0 until sourceTools.length()) {
                                val tool = sourceTools.getJSONObject(index)
                                val name = tool.optJSONObject("function")?.optString("name").orEmpty()
                                if (!AgentToolRequirements.requiresGuiControl(name)) {
                                    filtered.put(tool)
                                }
                            }
                        }
                    }
                } else {
                    null
                }
            val runToolExecutor = AgentModelClient.ToolExecutor { call ->
                if (isTeamSession && !teamHasDelegated &&
                    call.name in setOf("write_file", "edit_file", "terminal", "terminal_job")
                ) {
                    return@ToolExecutor AgentModelClient.ToolResult(
                        JSONObject()
                            .put("ok", false)
                            .put("code", "TEAM_PLAN_REQUIRED")
                            .put("message", "团队模式：先输出分工表并用 subagent 派活，再动手改文件或跑命令")
                            .toString(),
                        sensitive = false,
                    )
                }
                if (call.name == "subagent") {
                    teamHasDelegated = true
                    if (teamMaxMemberCalls > 0 && (teamMemberCalls >= teamMaxMemberCalls || teamBudgetExceeded)) {
                        return@ToolExecutor AgentModelClient.ToolResult(
                            JSONObject()
                                .put("ok", false)
                                .put("code", "BUDGET_EXCEEDED")
                                .put("message", "团队已用满成员调用上限（" + teamMaxMemberCalls + " 次），请直接汇总现有结果")
                                .toString(),
                            sensitive = false,
                        )
                    }
                    val outcome = subagentExecutor.execute(call.round, call)
                    // 只有真的跑起来才计数：失败、被拒、无效调用不消耗额度。
                    if (runCatching { JSONObject(outcome.content).optBoolean("ok") }.getOrDefault(false)) {
                        teamMemberCalls += 1
                    }
                    return@ToolExecutor outcome
                }
                if (call.name in ImageGenToolCatalog.names) {
                    if (!Prefs.isToolEnabled(call.name)) {
                        AgentModelClient.ToolResult(
                            JSONObject()
                                .put("ok", false)
                                .put("code", "TOOL_DISABLED")
                                .put("message", "工具 ${call.name} 已在工具列表中关闭，本次未执行")
                                .toString(),
                        )
                    } else {
                        imageGenToolExecutor.execute(call)
                    }
                } else if (call.name in ScheduledTaskToolCatalog.manageNames) {
                    scheduledToolExecutor.executeManage(call)
                } else if (call.name in ScheduledTaskToolCatalog.selfRunNames) {
                    scheduledToolExecutor.executeSelfRun(call)
                } else if (scheduledRunContext != null &&
                    !scheduledRunContext.capabilities.guiTools &&
                    AgentToolRequirements.requiresGuiControl(call.name)
                ) {
                    AgentModelClient.ToolResult(
                        JSONObject()
                            .put("ok", false)
                            .put("code", "GUI_DISABLED_IN_SCHEDULED_TASK")
                            .put("message", "当前定时任务未开启应用界面（GUI）操作权限，本次未执行")
                            .toString(),
                    )
                } else if (call.name in AgentSubagentToolCatalog.names) {
                    if (!subagentAllowed()) {
                        AgentModelClient.ToolResult(
                            JSONObject()
                                .put("ok", false)
                                .put("code", "SUBAGENT_DISABLED")
                                .put("message", "Subagent 权限已关闭")
                                .toString(),
                        )
                    } else if (call.name == AgentSubagentToolCatalog.PROFILE_TOOL_NAME) {
                        subagentExecutor.executeProfileManagement(call)
                    } else {
                        subagentExecutor.execute(call.round, applyTeamMemberProfile(call, activeExpert))
                    }
                } else if (call.name == AgentConversationToolCatalog.READ_HISTORY && historyTool != null) {
                    historyTool.execute(call)
                } else if (call.name in CharacterMemoryTools.NAMES && characterMemoryTools != null) {
                    if (!Prefs.isToolEnabled(call.name)) {
                        AgentModelClient.ToolResult(
                            JSONObject()
                                .put("ok", false)
                                .put("code", "TOOL_DISABLED")
                                .put("message", "工具 ${call.name} 已在工具列表中关闭，本次未执行")
                                .toString(),
                        )
                    } else {
                        characterMemoryTools.execute(call)
                    }
                } else routingExecutor.execute(call).also { result ->
                    if (call.name == "memory_write") {
                        runCatching { JSONObject(result.content) }.getOrNull()
                            ?.takeIf { it.optBoolean("ok") }
                            ?.let { ConversationMemoryPins.recordOwnWrite(conversationId, it.optString("revision")) }
                    }
                }
            }
            // 收尾清理：把本次任务产生的文件清单交给模型自己判断要不要清。
            val cleanupScanSince = System.currentTimeMillis()
            var cleanupPrompted = false
            val completedResponse = AgentModelClient.complete(
                beforeFinalAnswer = { messages ->
                    if (!cleanupPrompted) {
                        val files = WorkspaceFileSnapshot.newFilesSince(appContext, cleanupScanSince)
                        if (files.isNotEmpty()) {
                            cleanupPrompted = true
                            messages.put(
                                JSONObject()
                                    .put("role", "user")
                                    .put("content", buildCleanupReminder(files)),
                            )
                            true
                        } else {
                            false
                        }
                    } else {
                        false
                    }
                },
                config = request.config,
                sessionId = request.effectiveModelSessionId,
                operationId = request.runId,
                initialUserMessageId = uiPayload?.promptMessageId(request.runId) ?: "user-${request.runId}",
                initialSupplementIndex = uiPayload?.lastSupplementIndex ?: 0,
                roleplayContext = roleplayContext,
                rewriteReply = request.operation == AgentRuntimeWire.OP_REWRITE_REPLY,
                compactOnly = request.operation == AgentRuntimeWire.OP_COMPACT,
                onContextSnapshot = { snapshot ->
                    // 压缩会把历史里的记忆写入摘要掉，下一轮需要重新注入最新记忆。
                    ConversationMemoryPins.forget(conversationId)
                    val committed = snapshot.copy(operationId = request.runId)
                    AgentRunCheckpointStore.saveContext(appContext, request.runId, committed)
                    session.updateContext(committed)
                },
                onTranscript = { transcript ->
                    AgentRunCheckpointStore.saveTranscript(appContext, request.runId, transcript)
                    session.updateTranscript(transcript)
                },
                capabilitiesProvider = { AgentToolCapabilities.capture(appContext) },
                prompt = request.prompt,
                assistantScreenContext = request.assistantScreenContext,
                extraSystemContext = listOfNotNull(
                    scheduledRunContext?.buildSystemGuidance()?.takeIf { it.isNotBlank() },
                    // 资料库：按本轮输入自动挑相关段落注入（专家正文、技能文档、你的资料）。
                    // 知识不再锁在某个专家里——任何会话都读得到。
                    io.github.mangi.eta.agent.library.LibraryStore
                        .relevantExcerpts(
                            appContext,
                            request.prompt,
                            io.github.mangi.eta.data.repository.LimitsRepository.limit(
                                io.github.mangi.eta.data.model.LimitCatalog.LIBRARY_INJECTION_CHARS,
                            ),
                        )
                        .takeIf { it.isNotBlank() }
                        ?.let { excerpts -> "<library_excerpts>\n" + excerpts + "\n</library_excerpts>" },
                    activeExpert?.persona?.takeIf { it.isNotBlank() }
                        ?.let { persona ->
                            val roster = MeetingRuntimeBridge.rosterFor(meetingRoom, currentModelLabel)
                                .ifBlank { teamRoster(activeExpert) }
                            "<expert_role>\n" + persona +
                                (if (roster.isBlank()) "" else "\n\n" + roster) +
                                "\n</expert_role>"
                        },
                    // 房间说明独立注入：没绑定专家时也要让模型知道自己按哪套流程、按哪些成员开会。
                    MeetingRuntimeBridge.rosterFor(meetingRoom, currentModelLabel)
                        .takeIf { it.isNotBlank() && activeExpert?.persona.isNullOrBlank() },
                    mentionedMembers.takeIf { it.isNotEmpty() }?.let { names ->
                        "<mentioned_members>\n本轮用户点名了：${names.joinToString("、")}。" +
                            "优先派给被点名的成员；其余成员按流程需要再派。\n</mentioned_members>"
                    },
                ).joinToString("\n\n"),
                toolFilter = combineToolFilters(
                    scheduledToolFilter,
                    expertToolFilter(activeExpert?.tools.orEmpty()),
                ),
                toolExecutor = runToolExecutor,
                images = request.images,
                history = request.history,
                runController = runController,
                skillContext = skillContext,
                memoryContext = memoryContext,
                additionalTools = runTools,
                executionContext = executor.terminalExecutionContext,
            ) { event ->
                if (event is AgentEvent.UsageReceived) {
                    teamTokensUsed += (event.usage.inputTokens ?: 0) + (event.usage.outputTokens ?: 0)
                    if (teamBudgetTokens > 0 && teamTokensUsed > teamBudgetTokens) {
                        teamBudgetExceeded = true
                    }
                }
                timing.accept(event)
                acceptEvent(
                    session,
                    event,
                    archivedEvents,
                    entrySurfaceGuard,
                    checkpointRecorder,
                )
            }
            response = completedResponse
            AgentRuntimeWire.RunResult(
                runId = request.runId,
                ok = true,
                content = completedResponse.content,
                reasoningContent = completedResponse.reasoningContent,
                transcript = completedResponse.transcript,
                contextSnapshot = completedResponse.contextSnapshot?.copy(operationId = request.runId),
                operation = request.operation,
                rewriteTargetMessageId = request.rewriteTargetMessageId,
            )
        } catch (throwable: Throwable) {
            // 失败时历史是否完整落盘不确定，放弃固定的记忆快照；记忆未变时重新注入的内容逐字节相同。
            ConversationMemoryPins.forget(memoryConversationId)
            cancelled = runController.isCancelled || throwable is AgentRunCancelledException
            val modelFailure = throwable as? AgentModelExecutionException
            val message = if (cancelled) {
                AppStrings.get(R.string.runtime_err_stopped, "已停止")
            } else {
                throwable.message ?: throwable.javaClass.simpleName
            }
            if (cancelled) {
                AndroidAgentLogger.info("Agent runtime stopped")
            } else {
                val requestFailure = modelFailure?.cause as? AgentModelFailure
                AndroidAgentLogger.error(
                    "Agent runtime failed: type=${throwable.safeLogType()}, " +
                        "model_code=${requestFailure?.code.orEmpty()}, " +
                        "cause_type=${requestFailure?.cause?.safeLogType().orEmpty()}"
                )
                val event = AgentEvent.RunFailed(message)
                runCatching {
                    acceptEvent(
                        session,
                        event,
                        archivedEvents,
                        entrySurfaceGuard,
                        checkpointRecorder,
                    )
                }.onFailure { checkpointFailure ->
                    AndroidAgentLogger.error(
                        "Agent runtime failure checkpoint failed: " +
                            "type=${checkpointFailure.safeLogType()}"
                    )
                    session.emit(event)
                }
            }
            AgentRuntimeWire.RunResult(
                runId = request.runId,
                ok = false,
                content = "",
                error = message,
                reasoningContent = modelFailure?.reasoningContent.orEmpty(),
                transcript = modelFailure?.transcript.orEmpty(),
                contextSnapshot = modelFailure?.contextSnapshot?.copy(operationId = request.runId) ?: session.contextSnapshot,
                operation = request.operation,
                rewriteTargetMessageId = request.rewriteTargetMessageId,
            )
        } finally {
            runCatching { toolsBinding?.close() }
            runCatching { toolExecutor?.close() }
            runCatching { guiRun?.close() }
            runCatching { browserBinding?.close() }
        }

        if (cancelled && session.isTerminal) {
            runCatching {
                persistArtifacts(snapshotRequest(request), result, snapshotArchivedEvents(archivedEvents))
            }.onFailure { throwable ->
                AndroidAgentLogger.error(
                    "Agent runtime cancelled result persistence failed: " +
                        "type=${throwable.safeLogType()}"
                )
            }
            return Outcome(
                result = result,
                entrySurfaceGuard = entrySurfaceGuard,
                shouldUpdateHost = true,
            )
        }

        val completedRequest = runCatching { snapshotRequest(request) }
            .getOrElse { throwable ->
                AndroidAgentLogger.error(
                    "Agent runtime request snapshot failed: type=${throwable.safeLogType()}"
                )
                request
            }
        val committed = session.complete(result) {
            runCatching { checkpointRecorder?.seal() }
                .onFailure { throwable ->
                    AndroidAgentLogger.error(
                        "Agent runtime checkpoint seal failed: type=${throwable.safeLogType()}"
                    )
                }
            runCatching { persistArtifacts(completedRequest, result, snapshotArchivedEvents(archivedEvents)) }
                .onFailure { throwable ->
                    AndroidAgentLogger.error(
                        "Agent runtime artifact persistence failed: type=${throwable.safeLogType()}"
                    )
                }
        }
        return Outcome(
            result = result,
            entrySurfaceGuard = entrySurfaceGuard,
            completedRequest = completedRequest.takeIf { committed },
            response = response.takeIf { committed },
            shouldUpdateHost = committed,
        )
    }

    /** 专家工具白名单：只放行专家声明的工具 + 基础交互工具。 */
    private fun expertToolFilter(allowed: Set<String>): ((JSONArray) -> JSONArray)? {
        if (allowed.isEmpty()) return null
        val always = setOf(
            "present_to_user", "ask_user", "memory_get", "memory_write",
            "skills_list", "skills_read", "skills_read_resource", "subagent",
        )
        return { sourceTools ->
            JSONArray().also { filtered ->
                for (index in 0 until sourceTools.length()) {
                    val tool = sourceTools.getJSONObject(index)
                    val name = tool.optJSONObject("function")?.optString("name").orEmpty()
                    if (name in allowed || name in always) filtered.put(tool)
                }
            }
        }
    }

    /** 团队专家：把成员目录写进团长上下文，便于按适用场景分派。 */
    /**
     * 团队模式：成员的工具集与人设由专家定义决定。
     *
     * 模型派发时若自行填了 `tools`，一律以专家定义覆盖，避免成员被收窄成只剩设备只读工具；
     * 专家定义了人设时，模型不填 `role` 就用专家正文。非团队会话、非本团成员一律原样返回。
     */
    private fun applyTeamMemberProfile(
        call: AgentModelClient.ToolCall,
        expert: io.github.mangi.eta.agent.expert.Expert?,
    ): AgentModelClient.ToolCall {
        if (expert?.type != "team") return call
        val args = runCatching { JSONObject(call.argumentsJson) }.getOrNull() ?: return call
        val memberId = args.optString("subagent_type").trim().lowercase()
        if (memberId.isEmpty() || memberId !in expert.members) return call
        val member = io.github.mangi.eta.agent.expert.ExpertCatalog.find(memberId) ?: return call
        if (member.tools.isNotEmpty()) {
            args.put("tools", JSONArray(member.tools.toList()))
        }
        if (args.optString("role").isBlank() && member.persona.isNotBlank()) {
            args.put("role", member.persona.take(2_000))
        }
        return call.copy(argumentsJson = args.toString())
    }


    /**
     * 收尾清理提醒：把本次任务期间新建/修改的文件列给模型，由它自己决定哪些是无用产物。
     * 判定权留给模型——它自己造的垃圾，它自己最清楚。
     */
    private val TEMPORARY_NAME_HINTS = listOf(
        "test", "tmp", "temp", "scratch", "probe", "debug", ".log", "hello", "demo",
    )

    private fun buildCleanupReminder(files: List<io.github.mangi.eta.agent.cleanup.WorkspaceNewFile>): String {
        val limit = io.github.mangi.eta.data.repository.LimitsRepository.limit(
            io.github.mangi.eta.data.model.LimitCatalog.DOWNLOAD_MAX_FILES,
        ).coerceIn(10, 500)
        val listed = files.take(limit)
        val overflow = files.size - listed.size
        return buildString {
            append("[收尾清理]\n")
            append("你本次任务在工作区留下了这些文件（本次任务期间新建或修改）：\n")
            listed.forEach { file ->
                append("- ")
                append(file.relative)
                append(" (")
                append(file.sizeBytes)
                append(" 字节)")
                if (looksTemporary(file.relative)) append("  ← 疑似临时/测试产物")
                append("\n")
            }
            if (overflow > 0) append("- ……另有 $overflow 个文件未列出\n")
            append("\n")
            append("上面是你本次任务留下的文件。**由你决定**哪些是这次任务产生的、对用户没用的垃圾")
            append("（测试脚本、临时日志、探针文件、下载的安装包、构建中间产物、重复下载的包等），把它们删掉。\n")
            append("必须保留：交付物、报告、用户需要的文件；以及本次任务之前就存在的文件。\n")
            append("用你自己的文件/终端工具清理，不要动清单之外的文件。\n")
            append("清完用一句话说明删了哪些、保留了哪些，不要为此重跑业务步骤。\n")
            append("如果你判断这些都有用，就直接说“都保留”并给出理由，不要反复纠结。")
        }
    }

    /** 文件名/路径看起来像临时或测试产物的，就标出来给模型参考。 */
    private fun looksTemporary(path: String): Boolean {
        val name = path.substringAfterLast('/').lowercase()
        return TEMPORARY_NAME_HINTS.any { name.contains(it) } ||
            path.contains("/build/") || path.contains("/.gradle/") ||
            path.contains("/__pycache__/") || name.endsWith(".apk") ||
            name.endsWith(".zip") || name.endsWith(".tar.gz")
    }

    private fun teamRoster(expert: io.github.mangi.eta.agent.expert.Expert): String {
        if (expert.type != "team" || expert.members.isEmpty()) return ""
        val members = expert.members.mapNotNull {
            io.github.mangi.eta.agent.expert.ExpertCatalog.find(it)
        }
        if (members.isEmpty()) return ""
        return buildString {
            appendLine("<team_members>")
            appendLine("## 强制协议（团队模式）")
            appendLine("1. 第一轮先输出分工表：每个成员一行，写清 成员 id / 目标 / 期望产出，并说明为什么这样分。")
            appendLine("2. 分工后必须用 subagent 工具并行派发（同一轮多个调用），不得自己把实现工作做完。")
            appendLine("3. 派发之前禁止调用 write_file / edit_file / terminal（会被工具层拒绝）。")
            appendLine("4. 收齐结果后由你汇总：谁做了什么、冲突点、未完成项。")
            appendLine("5. 现有成员不匹配时可调用 propose_expert 提议新专家；未获确认前不得派发给它。")
            appendLine()
            appendLine("你的团队（用 subagent 工具派发，subagent_type 填成员 id）：")
            members.forEach { member ->
                append("- ").append(member.id).append("（").append(member.displayName).append("）：")
                append(member.description.ifBlank { "无描述" })
                if (member.tools.isNotEmpty()) {
                    append("；工具：").append(member.tools.joinToString(", "))
                }
                appendLine()
            }
            append("</team_members>")
        }
    }

    private fun combineToolFilters(
        first: ((JSONArray) -> JSONArray)?,
        second: ((JSONArray) -> JSONArray)?,
    ): ((JSONArray) -> JSONArray)? = when {
        first == null -> second
        second == null -> first
        else -> { tools -> second(first(tools)) }
    }

    private fun acceptEvent(
        session: AgentRuntimeSession,
        event: AgentEvent,
        archivedEvents: MutableList<AgentEvent>?,
        entrySurfaceGuard: EntrySurfaceGuard?,
        checkpointRecorder: AgentRunCheckpointRecorder?,
    ) {
        checkpointRecorder?.accept(event)
        if (!session.emit(event)) return
        // 多 Subagent 并发会跨线程回调 acceptEvent；只缓存可落盘事件，避免瞬态进度堆积内存。
        if (archivedEvents != null) {
            event.recoveryProjection()?.let { durable ->
                synchronized(archivedEvents) {
                    archivedEvents.add(durable)
                }
            }
        }
        if (event is AgentEvent.ModelRetryScheduled) {
            AndroidAgentLogger.warn("Agent runtime event: ${event.toLogLine()}")
        } else if (event !is AgentEvent.AssistantBlockDelta) {
            AndroidAgentLogger.debug { "Agent runtime event: ${event.toLogLine()}" }
        }
        runCatching { onAcceptedEvent(event, entrySurfaceGuard) }
            .onFailure { throwable ->
                AndroidAgentLogger.warnThrottled("runtime_event_projection_failed") {
                    "Agent runtime event projection failed: type=${throwable.safeLogType()}"
                }
            }
    }

    private fun snapshotArchivedEvents(archivedEvents: MutableList<AgentEvent>?): List<AgentEvent> {
        if (archivedEvents == null) return emptyList()
        return synchronized(archivedEvents) { archivedEvents.toList() }
    }

    companion object {
        internal fun supportsHistoryTool(operation: String): Boolean =
            operation == AgentRuntimeWire.OP_CHAT || operation == AgentRuntimeWire.OP_COMPACT

        internal fun buildRunTools(
            mcpTools: JSONArray,
            subagentAllowed: Boolean,
            includeHistoryTool: Boolean,
            includeCharacterMemoryTools: Boolean,
            isToolEnabled: (String) -> Boolean = Prefs::isToolEnabled,
            includeScheduledManageTool: Boolean = false,
            includeScheduledSelfRunTools: Boolean = false,
            includeImageGenTool: Boolean = false,
        ): JSONArray = JSONArray(mcpTools.toString()).also { tools ->
            if (subagentAllowed) AgentSubagentToolCatalog.appendSchemas(tools)
            if (includeHistoryTool) tools.put(AgentConversationToolCatalog.schema())
            if (includeScheduledManageTool) ScheduledTaskToolCatalog.appendManageTool(tools)
            if (includeScheduledSelfRunTools) ScheduledTaskToolCatalog.appendSelfRunTools(tools)
            if (includeImageGenTool) ImageGenToolCatalog.appendTo(tools)
            if (includeCharacterMemoryTools) {
                val temp = JSONArray().also(CharacterMemoryTools::appendSchemas)
                for (index in 0 until temp.length()) {
                    val schema = temp.getJSONObject(index)
                    val name = schema.getJSONObject("function").getString("name")
                    if (isToolEnabled(name)) {
                        tools.put(schema)
                    }
                }
            }
        }
    }
}

/** 触发记忆草稿的关键词；命中后只生成待确认草稿。 */
private val MEMORY_SIGNAL = Regex("记住|以后都|我的偏好|别忘了|记一下|以后不要")
