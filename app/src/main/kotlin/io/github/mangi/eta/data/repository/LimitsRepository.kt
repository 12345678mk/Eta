package io.github.mangi.eta.data.repository

import android.content.Context
import io.github.mangi.eta.agent.terminal.TerminalPrivateStorage
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.model.LimitCatalog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.io.File

/**
 * 可配置上限的唯一入口。
 *
 * 优先级（从高到低）：
 * 1. `workspace/limits.json`（用户手写的覆盖文件，优先级最高，便于排查与批量调整）
 * 2. DataStore 里保存的用户设置（设置页「限制」写入）
 * 3. [LimitCatalog] 里的默认值（等于改造前的硬编码值）
 *
 * 所有取值都会被钳制在定义的合法范围内，配置损坏或越界都不会影响运行。
 */
internal object LimitsRepository {
    private const val OVERRIDE_FILE = "limits.json"

    /** 文件覆盖的缓存与有效期，避免每次读限额都碰磁盘。 */
    private const val OVERRIDE_TTL_MS = 3_000L

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var cached: Map<String, Int> = emptyMap()

    @Volatile
    private var overrideCache: Map<String, Int> = emptyMap()

    @Volatile
    private var overrideLoadedAt: Long = 0L

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun limitsFlow(): Flow<Map<String, Int>> =
        SettingsDataStore.limitsJsonFlow().map { parseStored(it) }

    /** 同步读取当前生效值（供工具、运行期等非 Compose 上下文使用）。 */
    fun limit(key: String): Int {
        val definition = LimitCatalog.find(key) ?: return 0
        overrideValue(key)?.let { return definition.clamp(it) }
        val stored = cached[key]
        if (stored != null) return definition.clamp(stored)
        val raw = SettingsDataStore.cachedLimitsJsonOrNull()
        if (!raw.isNullOrBlank()) {
            parseStored(raw)[key]?.let { return it }
        }
        return definition.defaultValue
    }

    suspend fun setLimit(key: String, value: Int) {
        val definition = LimitCatalog.find(key) ?: return
        val next = cached.toMutableMap()
        next[key] = definition.clamp(value)
        cached = next
        SettingsDataStore.setLimitsJson(next.toJson())
    }

    suspend fun resetLimit(key: String) {
        val next = cached.toMutableMap()
        next.remove(key)
        cached = next
        SettingsDataStore.setLimitsJson(next.toJson())
    }

    suspend fun resetAll() {
        cached = emptyMap()
        overrideCache = emptyMap()
        overrideLoadedAt = 0L
        SettingsDataStore.setLimitsJson("")
    }

    private fun parseStored(json: String): Map<String, Int> {
        val parsed = mutableMapOf<String, Int>()
        if (json.isNotBlank()) {
            runCatching { JSONObject(json) }.getOrNull()?.let { obj ->
                obj.keys().forEach { key ->
                    val definition = LimitCatalog.find(key) ?: return@forEach
                    parsed[key] = definition.clamp(obj.optInt(key, definition.defaultValue))
                }
            }
        }
        cached = parsed
        return parsed
    }

    private fun overrideValue(key: String): Int? {
        val context = appContext ?: return null
        val now = System.currentTimeMillis()
        if (now - overrideLoadedAt > OVERRIDE_TTL_MS) {
            overrideCache = readOverrideFile(context)
            overrideLoadedAt = now
        }
        return overrideCache[key]
    }

    private fun readOverrideFile(context: Context): Map<String, Int> {
        val file = overrideFile(context) ?: return emptyMap()
        val text = runCatching { file.readText() }.getOrNull() ?: return emptyMap()
        val parsed = mutableMapOf<String, Int>()
        runCatching { JSONObject(text) }.getOrNull()?.let { obj ->
            obj.keys().forEach { key ->
                val definition = LimitCatalog.find(key) ?: return@forEach
                parsed[key] = definition.clamp(obj.optInt(key, definition.defaultValue))
            }
        }
        return parsed
    }

    private fun overrideFile(context: Context): File? {
        val root = runCatching { TerminalPrivateStorage.workspace(context.filesDir) }.getOrNull() ?: return null
        val file = File(root, OVERRIDE_FILE)
        return if (file.isFile) file else null
    }

    private fun Map<String, Int>.toJson(): String {
        val obj = JSONObject()
        forEach { (key, value) -> obj.put(key, value) }
        return obj.toString()
    }
}
