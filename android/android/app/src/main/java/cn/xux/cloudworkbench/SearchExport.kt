package cn.xux.cloudworkbench

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.OutputStream
import org.json.JSONObject

internal fun searchMarkdown(
    question: String, rows: List<JSONObject>, result: JSONObject, filter: String, replies: Map<String, JSONObject>
) = buildString {
    appendLine("# $question")
    if (filter.isNotBlank()) appendLine("\n筛选条件 · $filter")
    for (row in rows) {
        val label = row.getString("label")
        appendLine(); appendLine("## $label")
        appendFacts(row)
        replies[label]?.let { reply ->
            appendLine(); appendLine("### 追问 · ${reply.getString("question")}")
            val detail = reply.getJSONObject("result")
            for (item in detail.getJSONArray("rows").objects()) {
                appendLine(); appendLine("#### ${item.getString("label")}")
                appendFacts(item)
            }
            appendMissing(detail)
        }
    }
    appendMissing(result)
}

private fun StringBuilder.appendFacts(row: JSONObject) {
    for (cell in row.getJSONArray("cells").objects()) {
        appendLine()
        val subject = cell.optString("subject")
        if (subject.isNotBlank()) appendLine("**$subject**")
        appendLine(cell.getString("text"))
        for (source in cell.getJSONArray("sources").objects()) {
            appendLine(); appendLine("> ${source.getString("quote")}")
            val title = source.getString("title").replace("]", "\\]")
            appendLine("[${source.getString("host")} · $title](<${source.getString("url")}>)")
        }
    }
}

private fun StringBuilder.appendMissing(result: JSONObject) {
    val missing = result.optJSONArray("missing") ?: return
    if (missing.length() > 0) {
        appendLine(); appendLine("待补齐出处")
        for (i in 0 until missing.length()) appendLine("- ${missing.getString(i)}")
    }
}

internal fun writeSearchPdf(content: String, output: OutputStream) {
    val doc = PdfDocument()
    try {
        var number = 0
        fun newPage() = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, ++number).create())
        var page = newPage()
        var y = 40
        fun finish() {
            page.canvas.drawText(number.toString(), 535f, 816f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f })
            doc.finishPage(page)
        }
        for (line in content.lineSequence()) {
            if (line.isBlank()) { y += 6; continue }
            val subject = line.startsWith("**") && line.endsWith("**")
            val heading = line.startsWith("#") || subject
            val link = line.startsWith("[") && line.endsWith(">)")
            val value = when {
                subject -> line.removeSurrounding("**")
                heading -> line.trimStart('#', ' ')
                link -> line.substringAfter("[").substringBeforeLast("](<") + "\n" + line.substringAfterLast("](<").removeSuffix(">)")
                else -> line.removePrefix("> ")
            }
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = when { line.startsWith("# ") -> 20f; heading -> 15f; link -> 10f; else -> 12f }
                color = if (link || heading) Color.rgb(25, 82, 85) else Color.DKGRAY
                typeface = if (heading) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            val layout = StaticLayout.Builder.obtain(value, 0, value.length, paint, 507)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build()
            var start = 0
            while (start < layout.lineCount) {
                val top = layout.getLineTop(start)
                if (y + layout.getLineBottom(start) - top > 790) { finish(); page = newPage(); y = 40 }
                var end = start + 1
                while (end < layout.lineCount && y + layout.getLineBottom(end) - top <= 790) end++
                val height = layout.getLineBottom(end - 1) - top
                page.canvas.save()
                page.canvas.translate(44f, y.toFloat())
                page.canvas.clipRect(0, 0, 507, height)
                page.canvas.translate(0f, -top.toFloat())
                layout.draw(page.canvas)
                page.canvas.restore()
                y += height
                start = end
            }
            y += 3
        }
        finish()
        doc.writeTo(output)
    } finally { doc.close() }
}
