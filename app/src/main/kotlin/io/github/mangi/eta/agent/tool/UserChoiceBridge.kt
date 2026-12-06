package io.github.mangi.eta.agent.tool

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

/**
 * 选项交互桥：模型调用 ask_user 时阻塞等待用户在独立页面选择。
 *
 * 单进程内存实现（主进程），不跨进程；同一时刻只允许一个待决请求，
 * 新请求会覆盖旧请求并把旧请求按"超时/取消"返回，避免任务永久挂起。
 */
internal object UserChoiceBridge {

    data class Option(val id: String, val label: String, val detail: String = "")

    data class Pending(
        val requestId: String,
        val question: String,
        val options: List<Option>,
        val multiSelect: Boolean,
        val deadlineAt: Long,
        val remembered: List<String> = emptyList(),
    )

    var pending by mutableStateOf<Pending?>(null)
        private set

    private var latch: CountDownLatch? = null
    private var answer: JSONObject? = null

    val hasPending: Boolean get() = pending != null

    /**
     * 阻塞等待用户选择；返回给模型的 JSON 文本。
     * 关闭/超时/被新请求顶掉都返回明确结果，不抛异常。
     */
    fun request(
        question: String,
        options: List<Option>,
        multiSelect: Boolean,
        timeoutMs: Long,
        timeoutPolicy: String = "MODEL_DECIDES",
        remembered: List<String> = emptyList(),
    ): String {
        if (options.isEmpty()) {
            return resultJson(ok = false, reason = "NO_OPTIONS", selections = emptyList(), custom = "").toString()
        }
        val requestId = "choice-" + System.nanoTime()
        val deadline = System.currentTimeMillis() + timeoutMs
        val waitLatch = CountDownLatch(1)
        synchronized(this) {
            // 顶掉上一个未决请求
            latch?.let { previous ->
                answer = resultJson(ok = false, reason = "SUPERSEDED", selections = emptyList(), custom = "")
                previous.countDown()
            }
            pending = Pending(requestId, question, options, multiSelect, deadline, remembered)
            latch = waitLatch
            answer = null
        }
        val effectiveTimeout = if (timeoutPolicy == "WAIT") {
            (timeoutMs * 2).coerceAtMost(900_000L)
        } else {
            timeoutMs
        }
        val answered = waitLatch.await(effectiveTimeout.coerceAtLeast(1_000), TimeUnit.MILLISECONDS)
        val payload = synchronized(this) {
            val value = if (answered) answer else null
            pending = null
            latch = null
            answer = null
            value ?: when (timeoutPolicy) {
                "DEFAULT_OPTION" -> resultJson(
                    ok = true,
                    reason = "TIMEOUT_DEFAULT",
                    selections = listOf(options.first().id),
                    custom = "",
                    multi = multiSelect,
                )
                else -> resultJson(ok = false, reason = "TIMEOUT", selections = remembered, custom = "")
            }
        }
        return payload.toString()
    }

    /** 用户在页面提交；返回是否命中当前待决请求。 */
    fun submit(selectedIds: List<String>, customText: String): Boolean {
        synchronized(this) {
            val current = pending ?: return false
            val valid = selectedIds.filter { id -> current.options.any { it.id == id } }
            answer = resultJson(
                ok = true,
                reason = "",
                selections = valid,
                custom = customText.trim(),
                multi = current.multiSelect,
            )
            latch?.countDown()
            pending = null
            latch = null
            return true
        }
    }

    /** 主动取消（例如用户停止任务）。 */
    fun cancelAll() {
        synchronized(this) {
            answer = resultJson(ok = false, reason = "CANCELLED", selections = emptyList(), custom = "")
            latch?.countDown()
            latch = null
            pending = null
        }
    }

    private fun resultJson(
        ok: Boolean,
        reason: String,
        selections: List<String>,
        custom: String,
        multi: Boolean = false,
    ): JSONObject = JSONObject()
        .put("ok", ok)
        .put("reason", reason)
        .put("selections", JSONArray(selections))
        .put("custom", custom)
        .put("multi_select", multi)
}
