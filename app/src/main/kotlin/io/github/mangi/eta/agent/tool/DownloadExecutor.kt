package io.github.mangi.eta.agent.tool

import android.content.Context
import io.github.mangi.eta.agent.model.provider.AgentHttpClient
import io.github.mangi.eta.data.model.LimitCatalog
import io.github.mangi.eta.data.repository.LimitsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * `download` 工具的执行体。
 *
 * 规则：
 * - 只允许下载**源库白名单**里的域名，防止模型被诱导去拉任意地址的文件；
 * - GitHub 类地址会自动套用加速镜像并竞速，谁先可用用谁；
 * - 大小上限与超时读限额，可在「限制」页调整；
 * - 落点固定在 `workspace/downloads/`。
 */
internal class DownloadExecutor(
    private val context: Context,
    private val client: OkHttpClient = AgentHttpClient.client,
) {

    /** 同步入口：工具执行器不是挂起上下文。 */
    fun execute(args: JSONObject): String = kotlinx.coroutines.runBlocking(Dispatchers.IO) {
        val timeoutSec = LimitsRepository.limit(LimitCatalog.DOWNLOAD_TIMEOUT_SEC).coerceAtLeast(10)
        runCatching {
            kotlinx.coroutines.withTimeout(timeoutSec * 1_000L) { executeSuspend(args) }
        }.getOrElse { error ->
            if (error is kotlinx.coroutines.TimeoutCancellationException) {
                error("DOWNLOAD_TIMEOUT", "下载超过 ${timeoutSec} 秒未完成，已中止。可在「设置 → 限制 → 下载超时」调大。")
            } else {
                error("DOWNLOAD_FAILED", error.message ?: "下载失败")
            }
        }
    }

    suspend fun executeSuspend(args: JSONObject): String = withContext(Dispatchers.IO) {
        // 单次下载总超时走「设置 → 限制」，默认 600 秒；超时按可重试失败返回。
        val timeoutSec = LimitsRepository.limit(LimitCatalog.DOWNLOAD_TIMEOUT_SEC)
        val url = args.optString("url").trim()
        if (url.isEmpty()) {
            return@withContext error("DOWNLOAD_URL_REQUIRED", "请提供要下载的 URL")
        }
        val uri = runCatching { java.net.URI(url) }.getOrNull()
        val scheme = uri?.scheme?.lowercase().orEmpty()
        if (scheme != "http" && scheme != "https") {
            return@withContext error("DOWNLOAD_URL_INVALID", "只支持 http/https 地址")
        }
        val host = uri?.host.orEmpty()
        val catalog = DownloadSources.catalog(context)
        val allowedHosts = DownloadSources.allowedHosts(context)
        if (allowedHosts.none { host == it || host.endsWith(".$it") }) {
            return@withContext error(
                "DOWNLOAD_SOURCE_NOT_ALLOWED",
                "$host 不在下载源白名单内。内置源与镜像已内置；如需下载其他站点，" +
                    "请到「设置 → 下载源」把它加成自定义源后再试。",
            )
        }

        val maxBytes = args.optLong("max_bytes", 0L).takeIf { it > 0 }
            ?: LimitsRepository.limit(LimitCatalog.DOWNLOAD_MAX_BYTES).toLong()
        val expectedSha = args.optString("sha256").trim().lowercase().takeIf { it.length == 64 }
        val fileName = safeFileName(args.optString("dest").trim(), url)
        val target = File(DownloadSources.downloadsDir(context), fileName)
        if (target.exists() && target.length() > 0 && expectedSha == null) {
            return@withContext success(
                target = target,
                source = "本地已存在",
                elapsedMs = 0L,
                reused = true,
            )
        }

        val allowedMirrorHosts = DownloadSources.allowedMirrorHosts(context)
        val candidates = catalog.candidatesFor(url).filter { candidate ->
            val candidateHost = runCatching { java.net.URI(candidate).host?.lowercase() }.getOrNull()
            candidateHost == null || candidateHost in allowedMirrorHosts || candidateHost == host
        }
        val health = DownloadHealth.load(context)
        val cooldownHours = DownloadHealth.cooldownHours()
        val usable = candidates.filterNot { candidate ->
            val host = runCatching { java.net.URI(candidate).host }.getOrNull()
            val entry = host?.let { health[it] }
            DownloadHealth.isCoolingDown(entry, cooldownHours)
        }
        val ranked = rankByReachability(if (usable.isEmpty()) candidates else usable)
        if (ranked.isEmpty()) {
            return@withContext error("DOWNLOAD_UNREACHABLE", "所有候选地址都连不上")
        }

        val started = System.currentTimeMillis()
        var lastError: String? = null
        for (candidate in ranked.take(3)) {
            val outcome = fetchToFile(candidate, target, maxBytes)
            if (outcome.error != null) {
                lastError = outcome.error
                markHealth(context, candidate, ok = false, latencyMs = 0L)
                continue
            }
            val digest = sha256Of(target)
            if (expectedSha != null && digest != expectedSha) {
                target.delete()
                lastError = "校验失败：期望 sha256=$expectedSha，实际 $digest"
                markHealth(context, candidate, ok = false, latencyMs = 0L)
                continue
            }
            markHealth(context, candidate, ok = true, latencyMs = System.currentTimeMillis() - started)
            return@withContext success(
                target = target,
                source = candidate,
                elapsedMs = System.currentTimeMillis() - started,
                reused = false,
                sha256 = digest,
            )
        }
        error("DOWNLOAD_FAILED", lastError ?: "下载失败")
    }

    /** 记录一次下载结果：成功清零失败计数，失败累加（达到 2 次进入冷却）。 */
    private fun markHealth(context: Context, url: String, ok: Boolean, latencyMs: Long) {
        val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return
        val health = DownloadHealth.load(context).toMutableMap()
        val previous = health[host]
        health[host] = DownloadHealth.Entry(
            ok = ok,
            latencyMs = latencyMs,
            checkedAt = System.currentTimeMillis(),
            failures = if (ok) 0 else (previous?.failures ?: 0) + 1,
        )
        DownloadHealth.save(context, health)
    }

    private data class FetchOutcome(val error: String? = null)

    private fun fetchToFile(url: String, target: File, maxBytes: Long): FetchOutcome {
        val request = Request.Builder().url(url).header("User-Agent", "Eta-Download/1.0").build()
        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return FetchOutcome("HTTP ${response.code}")
                }
                val declared = response.header("Content-Length")?.toLongOrNull()
                if (declared != null && declared > maxBytes) {
                    return FetchOutcome("文件超出大小上限（$declared > $maxBytes 字节）")
                }
                val body = response.body ?: return FetchOutcome("响应为空")
                target.parentFile?.mkdirs()
                var written = 0L
                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            written += read
                            if (written > maxBytes) {
                                return FetchOutcome("文件超出大小上限（>$maxBytes 字节）")
                            }
                            output.write(buffer, 0, read)
                        }
                    }
                }
                FetchOutcome()
            }
        }.getOrElse { FetchOutcome(it.message ?: "网络错误") }
    }

    /** 并发 HEAD 探测候选地址，返回可达且响应最快的顺序。 */
    private fun rankByReachability(candidates: List<String>): List<String> {
        if (candidates.size <= 1) return candidates
        val pool = Executors.newFixedThreadPool(minOf(candidates.size, 6))
        return try {
            val futures = candidates.map { candidate ->
                pool.submit<Long> {
                    val request = Request.Builder().url(candidate).method("HEAD", null).build()
                    runCatching {
                        client.newCall(request).execute().use { response ->
                            if (response.isSuccessful) System.nanoTime() else Long.MAX_VALUE
                        }
                    }.getOrDefault(Long.MAX_VALUE)
                }
            }
            val scored = futures.map { future ->
                val latency = runCatching { future.get(6, TimeUnit.SECONDS) }.getOrDefault(Long.MAX_VALUE)
                latency
            }
            candidates.indices
                .sortedBy { index -> scored.getOrElse(index) { Long.MAX_VALUE } }
                .map { index -> candidates[index] }
        } finally {
            pool.shutdownNow()
        }
    }

    private fun safeFileName(requested: String, url: String): String {
        val fallback = runCatching {
            java.net.URI(url).path.substringAfterLast('/').substringBefore('?').ifBlank { "download.bin" }
        }.getOrDefault("download.bin")
        val candidate = requested.ifBlank { fallback }
        val safe = candidate.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('.', '_')
            .ifBlank { "download.bin" }
        return if (safe.length > 120) safe.take(120) else safe
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun success(
        target: File,
        source: String,
        elapsedMs: Long,
        reused: Boolean,
        sha256: String? = null,
    ): String = JSONObject()
        .put("ok", true)
        .put("path", target.absolutePath)
        .put("file", target.name)
        .put("bytes", target.length())
        .put("sha256", sha256 ?: sha256Of(target))
        .put("source", source)
        .put("elapsed_ms", elapsedMs)
        .put("reused", reused)
        .toString()

    private fun error(code: String, message: String): String = JSONObject()
        .put("ok", false)
        .put("code", code)
        .put("message", message)
        .toString()
}
