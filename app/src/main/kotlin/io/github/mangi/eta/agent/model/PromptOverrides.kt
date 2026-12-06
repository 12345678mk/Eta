package io.github.mangi.eta.agent.model

import android.content.Context
import java.io.File

/**
 * 提示词分片段覆盖：读取 `files/prompts.custom/` 下按文件名排序的 `*.md`，
 * 拼成一段系统提示注入。改文件后下一次请求即生效，无需重启。
 *
 * 命名约定（数字越小越靠前）：
 * ```
 * 00-identity.md   身份与人设
 * 10-rules.md      硬规则
 * 20-style.md      输出风格
 * 90-extra.md      其他补充
 * ```
 *
 * 与技能正文互不影响；片段内容原样注入，不做模板替换。
 */
internal object PromptOverrides {

    private const val DIR_NAME = "prompts.custom"
    private const val MAX_TOTAL_CHARS = 16_000
    private const val MAX_SINGLE_CHARS = 8_000

    private var dir: File? = null

    @Volatile
    private var cachedSignature: String = ""
    @Volatile
    private var cachedText: String = ""

    fun init(context: Context) {
        if (dir == null) {
            dir = File(context.applicationContext.filesDir, DIR_NAME)
        }
    }

    /** 覆盖目录；不存在时返回 null，由页面提示用户创建。 */
    fun directory(): File? = dir

    fun ensureDirectory(): File? {
        val target = dir ?: return null
        runCatching { target.mkdirs() }
        return target
    }

    fun listFiles(): List<File> {
        val target = dir ?: return emptyList()
        if (!target.isDirectory) return emptyList()
        return target.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".md", ignoreCase = true) }
            ?.sortedBy { it.name }
            .orEmpty()
    }

    /** 组合后的提示词片段；没有文件时返回空串。带 mtime/size 缓存，改文件自动失效。 */
    fun compose(): String {
        val files = listFiles()
        if (files.isEmpty()) {
            cachedSignature = ""
            cachedText = ""
            return ""
        }
        val signature = files.joinToString("|") { "${it.name}:${it.lastModified()}:${it.length()}" }
        if (signature == cachedSignature) return cachedText

        val builder = StringBuilder()
        files.forEach { file ->
            val content = runCatching { file.readText() }.getOrNull()?.trim().orEmpty()
            if (content.isEmpty()) return@forEach
            val body = if (content.length > MAX_SINGLE_CHARS) content.take(MAX_SINGLE_CHARS) else content
            builder.append("<!-- ").append(file.name).append(" -->\n")
            builder.append(body).append("\n\n")
            if (builder.length > MAX_TOTAL_CHARS) return@forEach
        }
        val text = builder.toString().trim()
        cachedSignature = signature
        cachedText = text
        return text
    }

    fun clearCache() {
        cachedSignature = ""
        cachedText = ""
    }
}
