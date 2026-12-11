package io.github.mangi.eta.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import org.json.JSONArray
import org.json.JSONObject
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.mangi.eta.data.model.AppearanceAccentColor
import io.github.mangi.eta.data.model.AppearancePaletteStyle
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.data.model.AssistantOverlaySettings
import io.github.mangi.eta.data.model.UserChoiceSettings
import io.github.mangi.eta.data.model.ConversationTitleSettings
import io.github.mangi.eta.data.model.ImageGenSettings
import io.github.mangi.eta.data.model.SpeechSettings
import io.github.mangi.eta.data.model.SubagentSettings
import io.github.mangi.eta.data.model.WebToolsSettings
import kotlinx.serialization.json.Json
import io.github.mangi.eta.data.model.Settings
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

internal object SettingsDataStore {
    private val SPEECH_SETTINGS = stringPreferencesKey("speech_settings_v1")
    private val WEB_TOOLS_SETTINGS = stringPreferencesKey("web_tools_settings_v1")
    private val IMAGE_GEN_SETTINGS = stringPreferencesKey("image_gen_settings_v1")
    private val SUBAGENT_SETTINGS = stringPreferencesKey("subagent_settings_v1")
    private val CONVERSATION_TITLE_SETTINGS = stringPreferencesKey("conversation_title_settings_v1")
    private val ASSISTANT_OVERLAY_SETTINGS = stringPreferencesKey("assistant_overlay_settings_v1")
    private val OLD_OUTPUT_POLICY_SETTINGS = stringPreferencesKey("break_armor_settings_v1")
    private val LIMITS = stringPreferencesKey("limits_v1")
    private val DEFAULT_MEETING_ROOM = stringPreferencesKey("default_meeting_room_v1")
    private val USER_CHOICE_SETTINGS = stringPreferencesKey("user_choice_settings_v1")
    private val EXPERT_DEFAULT = stringPreferencesKey("expert_default_v1")
    private val USER_CHOICE_HISTORY = stringPreferencesKey("user_choice_history_v1")
    private val EXPERT_BINDINGS = stringPreferencesKey("expert_bindings_v1")
    private val ROOM_BINDINGS = stringPreferencesKey("room_bindings_v1")
    private val EXPERT_PROPOSALS = stringPreferencesKey("expert_proposals_v1")
    private val MODEL_TIERS = stringPreferencesKey("model_tiers_v1")
    private val EXPERT_MODEL_OVERRIDES = stringPreferencesKey("expert_model_overrides_v1")
    private val MEMORY_DRAFTS = stringPreferencesKey("memory_drafts_v1")
    private val speechJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    fun speechSettingsFlow(): Flow<SpeechSettings> {
        ensureInitialized()
        return dataStore.data.map { prefs ->
            prefs[SPEECH_SETTINGS]?.let { speechJson.decodeFromString<SpeechSettings>(it) }
                ?: SpeechSettings()
        }
    }

    suspend fun speechSettings() = speechSettingsFlow().first()

    suspend fun setSpeechSettings(settings: SpeechSettings) {
        ensureInitialized()
        dataStore.edit { it[SPEECH_SETTINGS] = speechJson.encodeToString(settings) }
    }

    fun webToolsSettingsFlow(): Flow<WebToolsSettings> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map { prefs ->
                prefs[WEB_TOOLS_SETTINGS]?.let { raw ->
                    runCatching { speechJson.decodeFromString<WebToolsSettings>(raw) }.getOrNull()
                } ?: WebToolsSettings()
            }
    }

    suspend fun webToolsSettings(): WebToolsSettings = webToolsSettingsFlow().first()

    suspend fun setWebToolsSettings(settings: WebToolsSettings) {
        ensureInitialized()
        dataStore.edit { it[WEB_TOOLS_SETTINGS] = speechJson.encodeToString(settings) }
    }

    fun imageGenSettingsFlow(): Flow<ImageGenSettings> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map { prefs ->
                prefs[IMAGE_GEN_SETTINGS]?.let { raw ->
                    runCatching { speechJson.decodeFromString<ImageGenSettings>(raw) }.getOrNull()
                } ?: ImageGenSettings()
            }
    }

    suspend fun imageGenSettings(): ImageGenSettings = imageGenSettingsFlow().first()

    suspend fun setImageGenSettings(settings: ImageGenSettings) {
        ensureInitialized()
        dataStore.edit { it[IMAGE_GEN_SETTINGS] = speechJson.encodeToString(settings) }
    }

    fun subagentSettingsFlow(): Flow<SubagentSettings> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map { prefs ->
                prefs[SUBAGENT_SETTINGS]?.let { raw ->
                    runCatching { speechJson.decodeFromString<SubagentSettings>(raw) }.getOrNull()
                } ?: SubagentSettings()
            }
    }

    suspend fun subagentSettings(): SubagentSettings = subagentSettingsFlow().first()

    suspend fun setSubagentSettings(settings: SubagentSettings) {
        ensureInitialized()
        dataStore.edit { it[SUBAGENT_SETTINGS] = speechJson.encodeToString(settings) }
    }

    fun conversationTitleSettingsFlow(): Flow<ConversationTitleSettings> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map { prefs ->
                prefs[CONVERSATION_TITLE_SETTINGS]?.let { raw ->
                    runCatching { speechJson.decodeFromString<ConversationTitleSettings>(raw) }.getOrNull()
                } ?: ConversationTitleSettings()
            }
    }

    suspend fun conversationTitleSettings(): ConversationTitleSettings = conversationTitleSettingsFlow().first()

    suspend fun setConversationTitleSettings(settings: ConversationTitleSettings) {
        ensureInitialized()
        dataStore.edit { it[CONVERSATION_TITLE_SETTINGS] = speechJson.encodeToString(settings) }
    }

    fun assistantOverlaySettingsFlow(): Flow<AssistantOverlaySettings> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map { prefs ->
                prefs[ASSISTANT_OVERLAY_SETTINGS]?.let { raw ->
                    runCatching { speechJson.decodeFromString<AssistantOverlaySettings>(raw) }.getOrNull()
                } ?: AssistantOverlaySettings()
            }
    }

    suspend fun assistantOverlaySettings(): AssistantOverlaySettings = assistantOverlaySettingsFlow().first()

    suspend fun setAssistantOverlaySettings(settings: AssistantOverlaySettings) {
        ensureInitialized()
        dataStore.edit { it[ASSISTANT_OVERLAY_SETTINGS] = speechJson.encodeToString(settings) }
    }




    private const val STORE_NAME = "eta_settings"

    private val SELECTED_PROVIDER_ID = stringPreferencesKey("selected_provider_id")
    private val SELECTED_MODEL_ID = stringPreferencesKey("selected_model_id")
    private val OFFICIAL_MODEL_CATALOG_REVISION = intPreferencesKey("official_model_catalog_revision")
    private val MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
    private val LINUX_DISTRIBUTION = stringPreferencesKey("linux_distribution")
    private val APPEARANCE_THEME_MODE = stringPreferencesKey("appearance_theme_mode")
    private val APPEARANCE_MONET_ENABLED = booleanPreferencesKey("appearance_monet_enabled")
    private val APPEARANCE_PALETTE_STYLE = stringPreferencesKey("appearance_palette_style")
    private val APPEARANCE_ACCENT_COLOR = stringPreferencesKey("appearance_accent_color")
    private val APPEARANCE_PURE_BLACK_ENABLED = booleanPreferencesKey("appearance_pure_black_enabled")
    private val APPEARANCE_PROGRESSIVE_BLUR_ENABLED =
        booleanPreferencesKey("appearance_progressive_blur_enabled")
    private val APPEARANCE_SWIPE_DISMISS_ENABLED =
        booleanPreferencesKey("appearance_swipe_dismiss_enabled")
    private val APPEARANCE_PREDICTIVE_BACK_ENABLED =
        booleanPreferencesKey("appearance_predictive_back_enabled")
    private const val SELECTED_MODEL_BY_PROVIDER_PREFIX = "selected_model_id_by_provider."

    private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = STORE_NAME)

    @Volatile
    private lateinit var dataStore: DataStore<Preferences>

    @Volatile
    private var cachedSettings: Settings? = null


    /** 选项交互设置的内存镜像，供工具同步读取。 */
    @Volatile
    private var cachedUserChoice: UserChoiceSettings? = null

    /** 可配置上限的内存镜像，供非 Compose 代码同步读取。 */
    @Volatile
    private var cachedLimitsJson: String? = null

    fun init(context: Context) {
        if (!::dataStore.isInitialized) {
            dataStore = context.applicationContext.dataStore
        }
    }

    fun cachedSettingsOrNull(): Settings? = cachedSettings


    fun cachedUserChoiceSettings(): UserChoiceSettings =
        cachedUserChoice ?: UserChoiceSettings()

    @Volatile
    private var cachedExpertId: String? = null

    fun cachedDefaultExpertId(): String = cachedExpertId ?: ""

    fun defaultExpertIdFlow(): Flow<String> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map { prefs -> (prefs[EXPERT_DEFAULT] ?: "").also { cachedExpertId = it } }
    }

    suspend fun defaultExpertId(): String = defaultExpertIdFlow().first()

    suspend fun setDefaultExpertId(id: String) {
        ensureInitialized()
        dataStore.edit { it[EXPERT_DEFAULT] = id.trim() }
        cachedExpertId = id.trim()
    }

    /** 选项历史：问题 → 上次选中的选项 id 列表（最多保留 200 条）。 */
    suspend fun recordChoiceHistory(question: String, selections: List<String>) {
        if (question.isBlank() || selections.isEmpty()) return
        ensureInitialized()
        val key = question.trim().take(200)
        dataStore.edit { prefs ->
            val map = runCatching {
                JSONObject(prefs[USER_CHOICE_HISTORY] ?: "{}")
            }.getOrElse { JSONObject() }
            map.put(key, JSONArray(selections))
            if (map.length() > 200) {
                val keys = map.keys().asSequence().toList().takeLast(200)
                val trimmed = JSONObject()
                keys.forEach { k -> trimmed.put(k, map.get(k)) }
                prefs[USER_CHOICE_HISTORY] = trimmed.toString()
            } else {
                prefs[USER_CHOICE_HISTORY] = map.toString()
            }
        }
    }

    /** 会话 → 专家 id（覆盖全局默认）。 */
    suspend fun bindExpertToConversation(conversationId: String, expertId: String) {
        if (conversationId.isBlank()) return
        ensureInitialized()
        dataStore.edit { prefs ->
            val map = runCatching { JSONObject(prefs[EXPERT_BINDINGS] ?: "{}") }.getOrElse { JSONObject() }
            if (expertId.isBlank()) map.remove(conversationId) else map.put(conversationId, expertId)
            prefs[EXPERT_BINDINGS] = map.toString()
        }
    }

    suspend fun expertForConversation(conversationId: String?): String {
        if (conversationId.isNullOrBlank()) return ""
        ensureInitialized()
        val raw = dataStore.data.first()[EXPERT_BINDINGS] ?: return ""
        return runCatching { JSONObject(raw).optString(conversationId, "") }.getOrElse { "" }
    }

    /** 模型档位：fast / standard / strong → 具体 modelId。 */
    suspend fun modelTiers(): Map<String, String> {
        ensureInitialized()
        val raw = dataStore.data.first()[MODEL_TIERS] ?: return emptyMap()
        val obj = runCatching { JSONObject(raw) }.getOrElse { return emptyMap() }
        return obj.keys().asSequence().associateWith { obj.optString(it, "") }
    }

    suspend fun setModelTier(tier: String, modelId: String) {
        ensureInitialized()
        dataStore.edit { prefs ->
            val obj = runCatching { JSONObject(prefs[MODEL_TIERS] ?: "{}") }.getOrElse { JSONObject() }
            if (modelId.isBlank()) obj.remove(tier) else obj.put(tier, modelId)
            prefs[MODEL_TIERS] = obj.toString()
        }
    }

    /** 单个专家的模型覆盖（优先于档位）。 */
    suspend fun expertModelOverride(expertId: String): String {
        ensureInitialized()
        val raw = dataStore.data.first()[EXPERT_MODEL_OVERRIDES] ?: return ""
        return runCatching { JSONObject(raw).optString(expertId, "") }.getOrElse { "" }
    }

    suspend fun setExpertModelOverride(expertId: String, modelId: String) {
        ensureInitialized()
        dataStore.edit { prefs ->
            val obj = runCatching { JSONObject(prefs[EXPERT_MODEL_OVERRIDES] ?: "{}") }.getOrElse { JSONObject() }
            if (modelId.isBlank()) obj.remove(expertId) else obj.put(expertId, modelId)
            prefs[EXPERT_MODEL_OVERRIDES] = obj.toString()
        }
    }

    /** 专家提议：团长提交，用户确认后才写入专家目录。 */
    suspend fun addExpertProposal(name: String, persona: String, reason: String, tools: List<String>, skills: List<String>) {
        ensureInitialized()
        dataStore.edit { prefs ->
            val arr = runCatching { JSONArray(prefs[EXPERT_PROPOSALS] ?: "[]") }.getOrElse { JSONArray() }
            arr.put(
                JSONObject()
                    .put("name", name)
                    .put("persona", persona.take(4000))
                    .put("reason", reason.take(500))
                    .put("tools", JSONArray(tools))
                    .put("skills", JSONArray(skills))
                    .put("ts", System.currentTimeMillis()),
            )
            val trimmed = JSONArray()
            for (i in (arr.length() - 20).coerceAtLeast(0) until arr.length()) trimmed.put(arr.get(i))
            prefs[EXPERT_PROPOSALS] = trimmed.toString()
        }
    }

    suspend fun expertProposals(): List<JSONObject> {
        ensureInitialized()
        val raw = dataStore.data.first()[EXPERT_PROPOSALS] ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrElse { return emptyList() }
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.reversed()
    }

    suspend fun removeExpertProposal(ts: Long) {
        ensureInitialized()
        dataStore.edit { prefs ->
            val arr = runCatching { JSONArray(prefs[EXPERT_PROPOSALS] ?: "[]") }.getOrElse { JSONArray() }
            val kept = JSONArray()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                if (item.optLong("ts") != ts) kept.put(item)
            }
            prefs[EXPERT_PROPOSALS] = kept.toString()
        }
    }

    /** 记忆草稿：待用户确认后写入正式记忆。 */
    suspend fun addMemoryDraft(text: String, source: String) {
        val body = text.trim()
        if (body.isEmpty()) return
        ensureInitialized()
        dataStore.edit { prefs ->
            val arr = runCatching { JSONArray(prefs[MEMORY_DRAFTS] ?: "[]") }.getOrElse { JSONArray() }
            arr.put(
                JSONObject()
                    .put("text", body.take(800))
                    .put("source", source)
                    .put("ts", System.currentTimeMillis()),
            )
            val trimmed = JSONArray()
            val start = (arr.length() - 30).coerceAtLeast(0)
            for (i in start until arr.length()) trimmed.put(arr.get(i))
            prefs[MEMORY_DRAFTS] = trimmed.toString()
        }
    }

    suspend fun memoryDrafts(): List<JSONObject> {
        ensureInitialized()
        val raw = dataStore.data.first()[MEMORY_DRAFTS] ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrElse { return emptyList() }
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.reversed()
    }

    suspend fun removeMemoryDraft(ts: Long) {
        ensureInitialized()
        dataStore.edit { prefs ->
            val arr = runCatching { JSONArray(prefs[MEMORY_DRAFTS] ?: "[]") }.getOrElse { JSONArray() }
            val kept = JSONArray()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                if (item.optLong("ts") != ts) kept.put(item)
            }
            prefs[MEMORY_DRAFTS] = kept.toString()
        }
    }

    suspend fun lookupChoiceHistory(question: String): List<String> {
        ensureInitialized()
        val raw = dataStore.data.first()[USER_CHOICE_HISTORY] ?: return emptyList()
        val map = runCatching { JSONObject(raw) }.getOrElse { return emptyList() }
        val arr = map.optJSONArray(question.trim().take(200)) ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
    }

    fun userChoiceSettingsFlow(): Flow<UserChoiceSettings> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map { prefs ->
                (prefs[USER_CHOICE_SETTINGS]?.let { raw ->
                    runCatching { speechJson.decodeFromString<UserChoiceSettings>(raw) }.getOrNull()
                } ?: UserChoiceSettings()).also { cachedUserChoice = it }
            }
    }

    suspend fun userChoiceSettings(): UserChoiceSettings = userChoiceSettingsFlow().first()

    suspend fun setUserChoiceSettings(settings: UserChoiceSettings) {
        ensureInitialized()
        dataStore.edit { it[USER_CHOICE_SETTINGS] = speechJson.encodeToString(settings) }
        cachedUserChoice = settings
    }

    /** 会话 → 会议室 id（覆盖全局默认房间）。 */
    suspend fun bindRoomToConversation(conversationId: String, roomId: String) {
        if (conversationId.isBlank()) return
        ensureInitialized()
        dataStore.edit { prefs ->
            val map = runCatching { JSONObject(prefs[ROOM_BINDINGS] ?: "{}") }.getOrElse { JSONObject() }
            if (roomId.isBlank()) map.remove(conversationId) else map.put(conversationId, roomId)
            prefs[ROOM_BINDINGS] = map.toString()
        }
    }

    suspend fun roomForConversation(conversationId: String?): String {
        if (conversationId.isNullOrBlank()) return ""
        ensureInitialized()
        val raw = dataStore.data.first()[ROOM_BINDINGS] ?: return ""
        return runCatching { JSONObject(raw).optString(conversationId, "") }.getOrElse { "" }
    }

    /** 默认会议室 id：会话里开团队会时优先按这个房间的成员与参数派发。 */
    fun defaultMeetingRoomFlow(): Flow<String> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map { prefs -> prefs[DEFAULT_MEETING_ROOM].orEmpty() }
    }

    suspend fun setDefaultMeetingRoom(roomId: String) {
        ensureInitialized()
        dataStore.edit { prefs ->
            if (roomId.isBlank()) prefs.remove(DEFAULT_MEETING_ROOM) else prefs[DEFAULT_MEETING_ROOM] = roomId
        }
    }

    /** 可配置上限：原始 JSON（键 → 值），空串表示未改过任何项。 */
    fun limitsJsonFlow(): Flow<String> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map { prefs -> (prefs[LIMITS] ?: "").also { cachedLimitsJson = it } }
    }

    suspend fun setLimitsJson(json: String) {
        ensureInitialized()
        dataStore.edit { it[LIMITS] = json }
        cachedLimitsJson = json
    }

    fun cachedLimitsJsonOrNull(): String? = cachedLimitsJson

    fun settingsFlow(): Flow<Settings> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw cause
                }
            }
            .map { preferences -> preferences.toSettings().also { cachedSettings = it } }
    }

    suspend fun settings(): Settings = settingsFlow().first()

    suspend fun officialModelCatalogRevision(): Int {
        ensureInitialized()
        return dataStore.data.first()[OFFICIAL_MODEL_CATALOG_REVISION] ?: 0
    }

    suspend fun setOfficialModelCatalogRevision(revision: Int) {
        ensureInitialized()
        dataStore.edit { preferences ->
            preferences[OFFICIAL_MODEL_CATALOG_REVISION] = revision
        }
    }

    suspend fun updateSettings(transform: (Settings) -> Settings) {
        ensureInitialized()
        dataStore.edit { prefs ->
            val current = prefs.toSettings()
            val updated = transform(current)
            prefs.putOrRemove(SELECTED_PROVIDER_ID, updated.selectedProviderId)
            prefs.putOrRemove(SELECTED_MODEL_ID, updated.selectedModelId)
            prefs[MEMORY_ENABLED] = updated.memoryEnabled
            prefs.putAppearance(updated.appearance)
        }
    }

    fun selectedProviderIdFlow(): Flow<String?> =
        settingsFlow().map { it.selectedProviderId }

    fun selectedModelIdFlow(): Flow<String?> =
        settingsFlow().map { it.selectedModelId }

    suspend fun selectedModelIdForProvider(providerId: String): String? {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw cause
                }
            }
            .map { prefs -> prefs[selectedModelByProviderKey(providerId)] }
            .first()
    }

    fun memoryEnabledFlow(): Flow<Boolean> =
        settingsFlow().map { it.memoryEnabled }

    fun linuxDistributionFlow(): Flow<String?> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map { preferences -> preferences[LINUX_DISTRIBUTION] }
    }

    fun linuxBackendFlow(distribution: String): Flow<String?> {
        ensureInitialized()
        return dataStore.data.catch { cause ->
            if (cause is IOException) emit(emptyPreferences()) else throw cause
        }.map { it[stringPreferencesKey("linux_backend.$distribution")] }
    }

    suspend fun setLinuxBackend(distribution: String, backend: String?) {
        ensureInitialized()
        dataStore.edit { preferences ->
            val key = stringPreferencesKey("linux_backend.$distribution")
            if (backend == null) preferences.remove(key) else preferences[key] = backend
        }
    }

    fun appearanceSettingsFlow(): Flow<AppearanceSettings> =
        settingsFlow().map { it.appearance }

    suspend fun setSelectedProviderId(id: String?) {
        updateSettings { it.copy(selectedProviderId = id) }
    }

    suspend fun setSelectedModelId(id: String?) {
        updateSettings { it.copy(selectedModelId = id) }
    }

    suspend fun setSelection(providerId: String?, modelId: String?) {
        ensureInitialized()
        dataStore.edit { prefs ->
            val previousProviderId = prefs[SELECTED_PROVIDER_ID]
            val previousModelId = prefs[SELECTED_MODEL_ID]
            if (previousProviderId != null && previousModelId != null) {
                prefs[selectedModelByProviderKey(previousProviderId)] = previousModelId
            }

            prefs.putOrRemove(SELECTED_PROVIDER_ID, providerId)
            prefs.putOrRemove(SELECTED_MODEL_ID, modelId)
            if (providerId != null && modelId != null) {
                prefs[selectedModelByProviderKey(providerId)] = modelId
            }
        }
    }

    suspend fun clearSelectedModelIdForProvider(providerId: String) {
        ensureInitialized()
        dataStore.edit { prefs ->
            prefs.remove(selectedModelByProviderKey(providerId))
        }
    }

    suspend fun setMemoryEnabled(enabled: Boolean) {
        updateSettings { it.copy(memoryEnabled = enabled) }
    }

    suspend fun setLinuxDistribution(value: String?) {
        ensureInitialized()
        dataStore.edit { preferences -> preferences.putOrRemove(LINUX_DISTRIBUTION, value) }
    }

    suspend fun setAppearanceSettings(settings: AppearanceSettings) {
        updateSettings { it.copy(appearance = settings) }
    }

    suspend fun updateAppearanceSettings(transform: (AppearanceSettings) -> AppearanceSettings) {
        updateSettings { settings ->
            settings.copy(appearance = transform(settings.appearance))
        }
    }

    private fun ensureInitialized() {
        check(::dataStore.isInitialized) {
            "SettingsDataStore.init(context) must be called in Application.onCreate()"
        }
    }

    private fun selectedModelByProviderKey(providerId: String): Preferences.Key<String> =
        stringPreferencesKey("$SELECTED_MODEL_BY_PROVIDER_PREFIX$providerId")

    private fun MutablePreferences.putOrRemove(key: Preferences.Key<String>, value: String?) {
        if (value.isNullOrBlank()) {
            remove(key)
        } else {
            this[key] = value
        }
    }

    private fun Preferences.toSettings(): Settings = Settings(
        selectedProviderId = this[SELECTED_PROVIDER_ID],
        selectedModelId = this[SELECTED_MODEL_ID],
        memoryEnabled = this[MEMORY_ENABLED] ?: true,
        appearance = AppearanceSettings(
            themeMode = AppearanceThemeMode.fromPersistedValue(this[APPEARANCE_THEME_MODE]),
            monetEnabled = this[APPEARANCE_MONET_ENABLED] ?: false,
            paletteStyle = AppearancePaletteStyle.fromPersistedValue(this[APPEARANCE_PALETTE_STYLE]),
            accentColor = AppearanceAccentColor.fromPersistedValue(this[APPEARANCE_ACCENT_COLOR]),
            pureBlackEnabled = this[APPEARANCE_PURE_BLACK_ENABLED] ?: false,
            progressiveBlurEnabled = this[APPEARANCE_PROGRESSIVE_BLUR_ENABLED] ?: true,
            swipeDismissEnabled = this[APPEARANCE_SWIPE_DISMISS_ENABLED] ?: true,
            predictiveBackEnabled = this[APPEARANCE_PREDICTIVE_BACK_ENABLED] ?: true,
        ),
    )

    private fun MutablePreferences.putAppearance(settings: AppearanceSettings) {
        this[APPEARANCE_THEME_MODE] = settings.themeMode.persistedValue
        this[APPEARANCE_MONET_ENABLED] = settings.monetEnabled
        this[APPEARANCE_PALETTE_STYLE] = settings.paletteStyle.persistedValue
        this[APPEARANCE_ACCENT_COLOR] = settings.accentColor.persistedValue
        this[APPEARANCE_PURE_BLACK_ENABLED] = settings.pureBlackEnabled
        this[APPEARANCE_PROGRESSIVE_BLUR_ENABLED] = settings.progressiveBlurEnabled
        this[APPEARANCE_SWIPE_DISMISS_ENABLED] = settings.swipeDismissEnabled
        this[APPEARANCE_PREDICTIVE_BACK_ENABLED] = settings.predictiveBackEnabled
    }
}
