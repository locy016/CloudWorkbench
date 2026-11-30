package cn.xux.cloudworkbench

import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream

internal fun searchNotes(page: EventPage, doc: SearchDocument, blocks: List<CanvasBlock>, professional: Boolean): String {
    val references = linkedMapOf<String, Citation>()
    val allowed = blocks.flatMap { b -> b.cells.flatMap { it.refs } + b.rows.flatMap { it.values.values } }.toSet()
    fun cite(item: Citation): String {
        references.putIfAbsent(item.id, item)
        return "[${references.keys.indexOf(item.id) + 1}]"
    }
    fun plain(value: String) = value.replace(Regex("[\\r\\n]+"), " ").replace("<", "&lt;").replace(">", "&gt;")
        .replace("[", "\\[").replace("]", "\\]").replace("!", "\\!")
    return buildString {
        appendLine("# " + plain(page.query))
        appendLine()
        val claims = if (professional) doc.detailed.ifEmpty { doc.beginner } else doc.beginner.ifEmpty { doc.detailed }
        for (claim in claims.filter { it.citations.all { c -> c.id in allowed } }) {
            appendLine(plain(claim.text) + " " + claim.citations.joinToString(" ") { cite(it) })
            appendLine()
        }
        for (block in blocks) {
            appendLine("## " + plain(block.title))
            appendLine()
            if (block.rows.isNotEmpty()) for (row in block.rows) {
                appendLine("### " + plain(row.label))
                for ((label, id) in row.values) {
                    val item = doc.evidence.getValue(id)
                    appendLine("- " + plain(label) + " · " + plain(item.text) + " " + cite(item))
                }
                appendLine()
            } else for (cell in block.cells) {
                appendLine("### " + plain(cell.label))
                for (id in cell.refs) {
                    val item = doc.evidence.getValue(id)
                    appendLine("- " + plain(item.text) + " " + cite(item))
                }
                appendLine()
            }
        }
        appendLine("## 来源与引文")
        appendLine()
        references.values.forEachIndexed { index, c ->
            appendLine("${index + 1}. " + plain(c.report.article.publisher) + " · " + plain(c.report.article.title))
            appendLine("   > " + plain(c.text))
            c.report.article.link?.let { appendLine("   <" + it.replace(">", "%3E").replace("<", "%3C") + ">") }
            appendLine()
        }
    }
}

private fun writeSearchPdf(text: String, output: OutputStream) {
    val pdf = PdfDocument()
    try {
        val paint = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 12f }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, 515)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build()
        var start = 0
        var index = 1
        while (start < layout.lineCount) {
            val top = layout.getLineTop(start)
            var end = start + 1
            while (end < layout.lineCount && layout.getLineBottom(end) - top <= 750) end++
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, index++).create())
            page.canvas.save()
            page.canvas.translate(40f, 40f)
            page.canvas.clipRect(0f, 0f, 515f, (layout.getLineBottom(end - 1) - top).toFloat())
            page.canvas.translate(0f, -top.toFloat())
            layout.draw(page.canvas)
            page.canvas.restore()
            pdf.finishPage(page)
            start = end
        }
        pdf.writeTo(output)
    } finally {
        pdf.close()
    }
}

@Composable
internal fun ExportSearch(page: EventPage, doc: SearchDocument, blocks: List<CanvasBlock>, professional: Boolean,
    recent: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val notes = remember { searchNotes(page, doc, blocks, professional) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    fun save(uri: android.net.Uri?, pdf: Boolean) {
        if (uri == null) return
        scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { output ->
                        if (pdf) writeSearchPdf(notes, output) else output.write(notes.toByteArray(Charsets.UTF_8))
                    }
                }
                close()
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { error = true }
            finally { busy = false }
        }
    }
    val markdown = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { save(it, false) }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { save(it, true) }
    val name = page.query.filter { it.isLetterOrDigit() || it == ' ' }.take(40).ifBlank { "搜索页面" }
    AlertDialog(onDismissRequest = { if (!busy) close() }, title = { Text("导出搜索页") },
        text = { Column {
            Text(if (recent) "保存近一年筛选后的资料、引文和原文地址。" else "保存当前页面的资料、引文和原文地址。")
            if (busy) LinearProgressIndicator()
            if (error) Text("写入失败，请重新选择保存位置。")
            TextButton(enabled = !busy, onClick = { markdown.launch("$name.md") }) { Text("保存 Markdown") }
            TextButton(enabled = !busy, onClick = { pdf.launch("$name.pdf") }) { Text("保存 PDF") }
        } }, confirmButton = { TextButton(enabled = !busy, onClick = close) { Text("关闭") } })
}
