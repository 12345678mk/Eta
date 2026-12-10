package io.github.mangi.eta.agent.cleanup

import android.content.Context
import io.github.mangi.eta.agent.terminal.TerminalPrivateStorage
import java.io.File

/** 收尾清理用的一次性文件快照。 */
internal data class WorkspaceNewFile(
    val path: String,
    val relative: String,
    val sizeBytes: Long,
    val modifiedAt: Long,
)

/**
 * 找出「本次任务期间新建或修改」的工作区文件。
 *
 * 用修改时间判定：任务开始时间之后被动过的文件才可能是本次产生的，
 * 任务之前就存在的文件一律不会出现在结果里，避免误伤用户自己的东西。
 */
internal object WorkspaceFileSnapshot {
    private const val MAX_DEPTH = 3

    fun newFilesSince(
        context: Context,
        sinceMillis: Long,
        limit: Int = 500,
    ): List<WorkspaceNewFile> {
        val root = runCatching { TerminalPrivateStorage.workspace(context.filesDir) }.getOrNull() ?: return emptyList()
        if (!root.isDirectory) return emptyList()
        val result = mutableListOf<WorkspaceNewFile>()
        collect(root, root, sinceMillis, limit, result, 0)
        return result
    }

    private fun collect(
        root: File,
        current: File,
        sinceMillis: Long,
        limit: Int,
        out: MutableList<WorkspaceNewFile>,
        depth: Int,
    ) {
        if (out.size >= limit || depth > MAX_DEPTH) return
        val children = runCatching { current.listFiles() }.getOrNull() ?: return
        children.forEach { child ->
            if (out.size >= limit) return@forEach
            if (child.name == ".trash" || child.name.startsWith(".git")) return@forEach
            if (child.isDirectory) {
                collect(root, child, sinceMillis, limit, out, depth + 1)
            } else if (child.isFile) {
                val modified = runCatching { child.lastModified() }.getOrDefault(0L)
                if (modified >= sinceMillis) {
                    out.add(
                        WorkspaceNewFile(
                            path = child.absolutePath,
                            relative = runCatching { child.relativeTo(root).path }.getOrDefault(child.name),
                            sizeBytes = runCatching { child.length() }.getOrDefault(0L),
                            modifiedAt = modified,
                        ),
                    )
                }
            }
        }
    }
}
