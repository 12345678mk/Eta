package io.github.mangi.eta.agent.tool

import android.content.Context
import io.github.mangi.eta.agent.terminal.TerminalPrivateStorage
import io.github.mangi.eta.data.model.DownloadMirror
import io.github.mangi.eta.data.model.DownloadSourceCatalog
import io.github.mangi.eta.data.model.DownloadSourceEntry
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 下载源加载器。
 *
 * - 内置清单：`assets/download_sources.json`（脚本生成，含镜像、通用源与常用工具直链）
 * - 用户自定义：`workspace/downloads/sources.json`（可在设置页添加）
 *
 * 下载只允许落在白名单域名上，防止 AI 被诱导去下载任意地址的文件。
 */
internal object DownloadSources {
    private const val ASSET_FILE = "download_sources.json"
    private const val CUSTOM_DIR = "downloads"
    private const val CUSTOM_FILE = "sources.json"
    private const val DISABLED_FILE = "sources_disabled.json"

    @Volatile
    private var cached: DownloadSourceCatalog? = null

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun catalog(context: Context): DownloadSourceCatalog {
        cached?.let { return it }
        return load(context).also { cached = it }
    }

    fun refresh(context: Context): DownloadSourceCatalog = load(context).also { cached = it }

    /** 生效中的源所覆盖的域名（已排除被禁用的源）。 */
    fun allowedHosts(context: Context): Set<String> {
        val off = disabledIds(context)
        val catalog = catalog(context)
        val hosts = linkedSetOf<String>()
        catalog.mirrors.filter { it.name !in off }.forEach { mirror ->
            hostOf(mirror.prefix)?.let { hosts += it }
        }
        catalog.sources.filter { it.id !in off }.forEach { entry -> entry.urls.forEach { hostOf(it)?.let(hosts::add) } }
        catalog.direct.filter { it.id !in off }.forEach { entry -> entry.urls.forEach { hostOf(it)?.let(hosts::add) } }
        catalog.custom.filter { it.id !in off }.forEach { entry -> entry.urls.forEach { hostOf(it)?.let(hosts::add) } }
        return hosts
    }

    /** 生效中的镜像域名（用于镜像候选过滤）。 */
    fun allowedMirrorHosts(context: Context): Set<String> {
        val off = disabledIds(context)
        return catalog(context).mirrors.filter { it.name !in off }.mapNotNull { hostOf(it.prefix) }.toSet()
    }

    private fun hostOf(url: String): String? = runCatching {
        java.net.URI(url).host?.lowercase()?.takeIf { it.isNotBlank() }
    }.getOrNull()

    /** 被用户禁用（内置或自定义）的源 id 清单。 */
    fun disabledIds(context: Context): Set<String> {
        val file = File(downloadsDir(context), DISABLED_FILE)
        if (!file.isFile) return emptySet()
        val text = runCatching { file.readText() }.getOrNull() ?: return emptySet()
        return runCatching {
            val array = JSONArray(text)
            (0 until array.length()).mapNotNull { array.optString(it)?.trim()?.takeIf(String::isNotEmpty) }.toSet()
        }.getOrDefault(emptySet())
    }

    fun setDisabled(context: Context, id: String, disabled: Boolean) {
        val current = disabledIds(context).toMutableSet()
        if (disabled) current += id else current -= id
        val file = File(downloadsDir(context), DISABLED_FILE)
        runCatching { file.writeText(JSONArray(current.toList()).toString(), Charsets.UTF_8) }
    }

    /** 自定义源文件路径（设置页写入用）。 */
    fun customSourcesFile(context: Context): File {
        val root = TerminalPrivateStorage.workspace(context.filesDir)
        val dir = File(root, CUSTOM_DIR)
        if (!dir.exists()) dir.mkdirs()
        return File(dir, CUSTOM_FILE)
    }

    /** 下载落点目录。 */
    fun downloadsDir(context: Context): File {
        val root = TerminalPrivateStorage.workspace(context.filesDir)
        val dir = File(root, CUSTOM_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /** 写入或覆盖一个自定义源。 */
    fun addCustom(context: Context, entry: DownloadSourceEntry) {
        val file = customSourcesFile(context)
        val merged = (readCustom(context).filterNot { it.id == entry.id } + entry)
        val array = JSONArray()
        merged.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("name", item.name)
                    .put("kind", item.kind)
                    .put("tags", JSONArray(item.tags))
                    .put("urls", JSONArray(item.urls)),
            )
        }
        val root = JSONObject().put("version", 1).put("sources", array)
        runCatching { file.writeText(root.toString(), Charsets.UTF_8) }
        refresh(context)
    }

    /** 删除一个自定义源。 */
    fun removeCustom(context: Context, id: String) {
        val file = customSourcesFile(context)
        val merged = readCustom(context).filterNot { it.id == id }
        val array = JSONArray()
        merged.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("name", item.name)
                    .put("kind", item.kind)
                    .put("tags", JSONArray(item.tags))
                    .put("urls", JSONArray(item.urls)),
            )
        }
        val root = JSONObject().put("version", 1).put("sources", array)
        runCatching { file.writeText(root.toString(), Charsets.UTF_8) }
        refresh(context)
    }

    private fun load(context: Context): DownloadSourceCatalog {
        val builtin = readAsset(context)
        val custom = readCustom(context)
        return DownloadSourceCatalog(
            version = builtin.version,
            mirrors = builtin.mirrors,
            sources = builtin.sources,
            direct = builtin.direct,
            custom = custom,
        )
    }

    private fun readAsset(context: Context): DownloadSourceCatalog {
        val text = runCatching {
            context.applicationContext.assets.open(ASSET_FILE).bufferedReader().use { it.readText() }
        }.getOrNull() ?: return DownloadSourceCatalog()
        return runCatching {
            val root = JSONObject(text)
            DownloadSourceCatalog(
                version = root.optInt("version", 1),
                mirrors = parseMirrors(root.optJSONArray("mirrors")),
                sources = parseEntries(root.optJSONArray("sources"), custom = false),
                direct = parseEntries(root.optJSONArray("direct"), custom = false),
            )
        }.getOrDefault(DownloadSourceCatalog())
    }

    private fun readCustom(context: Context): List<DownloadSourceEntry> {
        val file = runCatching { customSourcesFile(context) }.getOrNull() ?: return emptyList()
        if (!file.isFile) return emptyList()
        val text = runCatching { file.readText() }.getOrNull() ?: return emptyList()
        return runCatching {
            val root = JSONObject(text)
            val array = root.optJSONArray("sources") ?: JSONArray()
            parseEntries(array, custom = true)
        }.getOrDefault(emptyList())
    }

    private fun parseMirrors(array: JSONArray?): List<DownloadMirror> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val name = item.optString("name").trim()
            val prefix = item.optString("prefix").trim()
            if (name.isEmpty() || prefix.isEmpty()) null
            else DownloadMirror(name, prefix, item.optString("probe").trim())
        }
    }

    private fun parseEntries(array: JSONArray?, custom: Boolean): List<DownloadSourceEntry> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id").trim()
            if (id.isEmpty()) return@mapNotNull null
            val urls = item.optJSONArray("urls")?.let { list ->
                (0 until list.length()).mapNotNull { list.optString(it)?.trim()?.takeIf(String::isNotEmpty) }
            }.orEmpty()
            if (urls.isEmpty()) return@mapNotNull null
            val tags = item.optJSONArray("tags")?.let { list ->
                (0 until list.length()).mapNotNull { list.optString(it)?.trim()?.takeIf(String::isNotEmpty) }
            }.orEmpty()
            DownloadSourceEntry(
                id = id,
                name = item.optString("name").trim().ifEmpty { id },
                kind = item.optString("kind").trim().ifEmpty { "generic" },
                tags = tags,
                urls = urls,
                raw = item.optString("raw").trim().takeIf { it.isNotEmpty() },
                priority = item.optInt("priority", if (custom) 15 else 20),
                probe = item.optString("probe").trim(),
                custom = custom,
            )
        }
    }
}
