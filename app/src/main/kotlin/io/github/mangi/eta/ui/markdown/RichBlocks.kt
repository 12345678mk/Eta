package io.github.mangi.eta.ui.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 富代码块：```task / ```chart / ```gallery
 *
 * 解析失败时返回 false，由调用方回退成普通代码块（不抛错、不丢内容）。
 */
internal object RichBlocks {

    val languages = setOf("task", "chart", "gallery")

    @Composable
    fun Render(language: String, text: String): Boolean = when (language) {
        "task" -> TaskBlock(text)
        "chart" -> ChartBlock(text)
        "gallery" -> GalleryBlock(text)
        else -> false
    }

    @Composable
    private fun TaskBlock(text: String): Boolean {
        val items = text.lineSequence()
            .mapNotNull { raw ->
                val line = raw.trim()
                when {
                    line.startsWith("- [ ]") -> line.removePrefix("- [ ]").trim() to false
                    line.startsWith("- [x]") || line.startsWith("- [X]") ->
                        line.substring(5).trim() to true
                    line.startsWith("[ ]") -> line.removePrefix("[ ]").trim() to false
                    line.startsWith("[x]") || line.startsWith("[X]") -> line.substring(3).trim() to true
                    else -> null
                }
            }
            .filter { it.first.isNotBlank() }
            .take(20)
            .toList()
        if (items.isEmpty()) return false
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        ) {
            items.forEach { (title, done) ->
                Text(
                    text = (if (done) "☑ " else "☐ ") + title,
                    fontSize = 13.sp,
                    color = if (done) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
        }
        return true
    }

    @Composable
    private fun ChartBlock(text: String): Boolean {
        val rows = text.lineSequence()
            .mapNotNull { raw ->
                val line = raw.trim()
                if (line.isBlank()) return@mapNotNull null
                val parts = line.split(',', '\t')
                if (parts.size < 2) return@mapNotNull null
                val value = parts[1].trim().toDoubleOrNull() ?: return@mapNotNull null
                parts[0].trim() to value
            }
            .take(12)
            .toList()
        if (rows.isEmpty()) return false
        val max = rows.maxOf { it.second }.takeIf { it > 0.0 } ?: return false
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            rows.forEach { (label, value) ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = label.take(10),
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(end = 6.dp),
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(MiuixTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((value / max).toFloat().coerceIn(0.02f, 1f))
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(MiuixTheme.colorScheme.primary),
                        )
                    }
                    Text(
                        text = "  " + trimNumber(value),
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
        return true
    }

    @Composable
    private fun GalleryBlock(text: String): Boolean {
        val urls = text.lineSequence()
            .map { it.trim().removePrefix("- ").trim() }
            .filter { it.startsWith("http://") || it.startsWith("https://") }
            .take(9)
            .toList()
        if (urls.isEmpty()) return false
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            urls.forEach { url ->
                Text(
                    text = "🖼 " + url.substringAfterLast('/').take(40) + "  ·  " + url.take(60),
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
            Text(
                text = "（图片块暂以链接展示，点开可在浏览器查看）",
                fontSize = 10.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        return true
    }

    private fun trimNumber(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString()
        else String.format(java.util.Locale.US, "%.1f", value)
}
