package io.github.mangi.eta.agent.tool

import android.content.Context
import io.github.mangi.eta.agent.model.provider.AgentHttpClient
import io.github.mangi.eta.data.model.LimitCatalog
import io.github.mangi.eta.data.repository.LimitsRepository
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 下载源健康状态。
 *
 * - 结果写在 `workspace/downloads/sources_health.json`
 * - 连续失败或探测失败的源进入冷却（时长可配），冷却期内下载时直接跳过
 * - 体检由用户手动触发（设置页）或在下载时顺带探测，不做后台常驻任务
 */
internal object DownloadHealth {
    private const val HEALTH_FILE = "sources_health.json"

    data class Entry(
        val ok: Boolean,
        val latencyMs: Long,
        val checkedAt: Long,
        val failures: Int,
    )

    fun healthFile(context: Context): File = File(DownloadSources.downloadsDir(context), HEALTH_FILE)

    fun load(context: Context): Map<String, Entry> {
        val file = healthFile(context)
        if (!file.isFile) return emptyMap()
        val text = runCatching { file.readText() }.getOrNull() ?: return emptyMap()
        return runCatching {
            val root = JSONObject(text)
            val entries = root.optJSONObject("entries") ?: return emptyMap()
            val result = linkedMapOf<String, Entry>()
            entries.keys().forEach { key ->
                val item = entries.optJSONObject(key) ?: return@forEach
                result[key] = Entry(
                    ok = item.optBoolean("ok", true),
                    latencyMs = item.optLong("latencyMs", 0L),
                    checkedAt = item.optLong("checkedAt", 0L),
                    failures = item.optInt("failures", 0),
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun save(context: Context, entries: Map<String, Entry>) {
        val file = healthFile(context)
        runCatching {
            val obj = JSONObject()
            val inner = JSONObject()
            entries.forEach { (key, entry) ->
                inner.put(
                    key,
                    JSONObject()
                        .put("ok", entry.ok)
                        .put("latencyMs", entry.latencyMs)
                        .put("checkedAt", entry.checkedAt)
                        .put("failures", entry.failures),
                )
            }
            obj.put("entries", inner)
            file.writeText(obj.toString(), Charsets.UTF_8)
        }
    }

    /** 该源是否处于冷却期（连续失败过多）。 */
    fun isCoolingDown(entry: Entry?, cooldownHours: Int): Boolean {
        val current = entry ?: return false
        if (current.ok) return false
        if (current.failures < 2) return false
        val cooldownMs = cooldownHours.coerceAtLeast(1) * 60 * 60 * 1000L
        return System.currentTimeMillis() - current.checkedAt < cooldownMs
    }

    /**
     * 探测一批**源条目**（并发），返回 id → 结果。
     *
     * 每个条目用自己的真实探测地址（清单里写好的小文件），而不是拿域名凑数；
     * HEAD 被拒（405/403）时回退 `GET + Range: bytes=0-0`，避免把好源误判成死源。
     */
    fun probeSources(items: List<Pair<String, String>>, timeoutSeconds: Int = 8): Map<String, Entry> {
        if (items.isEmpty()) return emptyMap()
        val pool = Executors.newFixedThreadPool(items.size.coerceIn(1, 6))
        return try {
            val futures = items.map { (id, probeUrl) ->
                pool.submit<Pair<String, Entry>> {
                    id to probeOne(probeUrl, timeoutSeconds)
                }
            }
            val result = linkedMapOf<String, Entry>()
            futures.forEach { future ->
                runCatching { future.get(timeoutSeconds.toLong() + 4, TimeUnit.SECONDS) }
                    .getOrNull()?.let { (id, entry) -> result[id] = entry }
            }
            result
        } finally {
            pool.shutdownNow()
        }
    }

    /** 单个地址探测：先 HEAD，被拒就 GET + Range 只取首字节。 */
    private fun probeOne(url: String, timeoutSeconds: Int): Entry {
        val started = System.nanoTime()
        val head = runCatching {
            AgentHttpClient.client.newCall(
                Request.Builder().url(url).method("HEAD", null).build(),
            ).execute().use { it.isSuccessful }
        }.getOrDefault(false)
        if (head) {
            return Entry(true, (System.nanoTime() - started) / 1_000_000, System.currentTimeMillis(), 0)
        }
        val got = runCatching {
            AgentHttpClient.client.newCall(
                Request.Builder().url(url).header("Range", "bytes=0-0").build(),
            ).execute().use { it.isSuccessful }
        }.getOrDefault(false)
        return if (got) {
            Entry(true, (System.nanoTime() - started) / 1_000_000, System.currentTimeMillis(), 0)
        } else {
            Entry(false, 0, System.currentTimeMillis(), 1)
        }
    }

    /**
     * 探测一批地址（并发），返回每个地址的结果。
     *
     * @param urls 待探测的完整 URL
     */
    fun probe(urls: List<String>, timeoutSeconds: Int = 8): Map<String, Entry> {
        if (urls.isEmpty()) return emptyMap()
        val pool = Executors.newFixedThreadPool(urls.size.coerceIn(1, 6))
        return try {
            val futures = urls.map { url ->
                pool.submit<Pair<String, Entry>> {
                    val started = System.nanoTime()
                    val request = Request.Builder().url(url).method("HEAD", null).build()
                    val outcome = runCatching {
                        AgentHttpClient.client.newCall(request).execute().use { response ->
                            if (response.isSuccessful) {
                                Entry(true, (System.nanoTime() - started) / 1_000_000, System.currentTimeMillis(), 0)
                            } else {
                                Entry(false, 0, System.currentTimeMillis(), 1)
                            }
                        }
                    }.getOrElse { Entry(false, 0, System.currentTimeMillis(), 1) }
                    url to outcome
                }
            }
            val result = linkedMapOf<String, Entry>()
            futures.forEach { future ->
                runCatching { future.get(timeoutSeconds.toLong(), TimeUnit.SECONDS) }
                    .getOrNull()?.let { (url, entry) -> result[url] = entry }
            }
            result
        } finally {
            pool.shutdownNow()
        }
    }

    fun cooldownHours(): Int = LimitsRepository.limit(LimitCatalog.DOWNLOAD_SOURCE_COOLDOWN_HOURS)
}
