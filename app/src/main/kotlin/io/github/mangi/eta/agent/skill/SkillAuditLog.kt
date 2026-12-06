package io.github.mangi.eta.agent.skill

import android.content.Context
import io.github.mangi.eta.agent.skill.SkillTriggerEngine.Selection
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * 技能注入审计：把每次 run 的触发结果追加到 `files/skill_audit.jsonl`，
 * 供「设置 → 技能审计」查看，回答"为什么注入了/为什么没注入"。
 *
 * 只记录技能 id、命中词、正文长度与跳过原因，不记录用户输入全文（只留 120 字前缀）。
 */
internal object SkillAuditLog {

    private const val FILE_NAME = "skill_audit.jsonl"
    private const val MAX_BYTES = 256 * 1024L
    private const val KEEP_LINES = 100
    private const val PROMPT_PREFIX = 120

    private var file: File? = null

    fun init(context: Context) {
        if (file == null) {
            file = File(context.applicationContext.filesDir, FILE_NAME)
        }
    }

    fun record(
        runId: String,
        operation: String,
        prompt: String,
        selection: Selection,
    ) {
        val target = file ?: return
        val entry = buildEntry(runId, operation, prompt, selection)
        runCatching {
            target.parentFile?.mkdirs()
            if (target.exists() && target.length() > MAX_BYTES) {
                trim(target)
            }
            target.appendText(entry.toString() + "\n")
        }
    }

    private fun buildEntry(
        runId: String,
        operation: String,
        prompt: String,
        selection: Selection,
    ): JSONObject {
        val injected = JSONArray()
        selection.injections.forEach { item ->
            injected.put(
                JSONObject()
                    .put("id", item.skillId)
                    .put("mode", item.mode.name.lowercase())
                    .put("hits", JSONArray(item.matchedTriggers))
                    .put("chars", item.body.length),
            )
        }
        val mentions = JSONArray()
        selection.mentions.forEach { item ->
            mentions.put(
                JSONObject()
                    .put("id", item.skillId)
                    .put("hits", JSONArray(item.matchedTriggers)),
            )
        }
        val skipped = JSONArray()
        selection.skipped.forEach { (id, reason) ->
            skipped.put(JSONObject().put("id", id).put("reason", reason))
        }
        return JSONObject()
            .put("ts", System.currentTimeMillis())
            .put("runId", runId)
            .put("op", operation)
            .put("prompt", prompt.replace("\n", " ").take(PROMPT_PREFIX))
            .put("injected", injected)
            .put("mentions", mentions)
            .put("skipped", skipped)
    }

    private fun trim(target: File) {
        val lines = target.readLines()
        val kept = lines.takeLast(KEEP_LINES)
        target.writeText(kept.joinToString("\n", postfix = "\n"))
    }

    /** 读取最近 [limit] 条记录，最新在前。 */
    fun recent(limit: Int = 50): List<JSONObject> {
        val target = file ?: return emptyList()
        if (!target.exists()) return emptyList()
        return runCatching {
            target.readLines()
                .mapNotNull { line ->
                    runCatching { JSONObject(line) }.getOrNull()
                }
                .takeLast(limit)
                .reversed()
        }.getOrElse { emptyList() }
    }

    fun clear() {
        runCatching { file?.delete() }
    }
}
