package io.github.mangi.eta.agent.expert

import android.content.Context
import io.github.mangi.eta.agent.skill.SkillParser
import java.io.File

/**
 * 专家目录：内置（assets/builtin_experts）+ 自定义（workspace/experts/ 目录）。
 *
 * 自定义格式与 AiMini 一致：
 * ```markdown
 * ---
 * name: code-reviewer
 * displayName: 代码评审官
 * description: ...
 * category: dev
 * tools: [read_file, grep_files]
 * skills: [code-review-checklist]
 * ---
 * （人设正文）
 * ```
 */
internal object ExpertCatalog {

    private const val ASSET_DIR = "builtin_experts"
    private var appContext: Context? = null
    private var customDir: File? = null

    fun init(context: Context, workspaceRoot: File?) {
        appContext = context.applicationContext
        customDir = workspaceRoot?.let { File(it, "experts") }
    }

    fun listBuiltin(): List<Expert> {
        val context = appContext ?: return emptyList()
        val names = runCatching { context.assets.list(ASSET_DIR)?.toList().orEmpty() }
            .getOrElse { emptyList() }
        return names.filter { it.endsWith(".md") }.mapNotNull { file ->
            runCatching {
                context.assets.open("$ASSET_DIR/$file").bufferedReader().use { it.readText() }
            }.getOrNull()?.let { parse(it, builtin = true) }
        }.sortedBy { it.displayName }
    }

    fun listCustom(): List<Expert> {
        val dir = customDir ?: return emptyList()
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".md") }
            ?.sortedBy { it.name }
            ?.mapNotNull { file -> runCatching { file.readText() }.getOrNull()?.let { parse(it, builtin = false) } }
            .orEmpty()
    }

    fun listAll(): List<Expert> = listBuiltin() + listCustom()

    fun find(id: String): Expert? = listAll().firstOrNull { it.id == id }

    fun ensureCustomDir(): File? {
        val dir = customDir ?: return null
        runCatching { dir.mkdirs() }
        return dir
    }

    fun customDirectory(): File? = customDir

    private fun parse(raw: String, builtin: Boolean): Expert? {
        val parsed = SkillParser.parseSkillFileFromText(raw)
        val fm = parsed.frontmatter
        val id = fm["name"]?.trim().orEmpty().ifBlank { return null }
        val display = fm["displayName"]?.trim().orEmpty().ifBlank { id }
        val tools = SkillParser.splitList(fm["tools"]).let(ExpertToolMap::toEta)
        val skills = SkillParser.splitList(fm["skills"]).toSet()
        return Expert(
            id = id,
            displayName = display,
            description = fm["description"]?.trim().orEmpty(),
            category = fm["category"]?.trim().orEmpty().ifBlank { "general" },
            tools = tools,
            skills = skills,
            persona = parsed.body.trim(),
            type = fm["type"]?.trim().orEmpty().ifBlank { "single" },
            members = SkillParser.splitList(fm["members"]),
            budgetTokens = fm["budgetTokens"]?.trim()?.toIntOrNull() ?: 0,
            maxMemberCalls = fm["maxMemberCalls"]?.trim()?.toIntOrNull() ?: 0,
            builtin = builtin,
        )
    }
}
