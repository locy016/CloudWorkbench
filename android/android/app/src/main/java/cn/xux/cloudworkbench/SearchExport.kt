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

internal fun searchMarkdown(question: String, rows: List<JSONObject>) = buildString {
    appendLine("# $question")
    for (row in rows) {
        appendLine(); appendLine("## ${row.getString("label")}")
        for (cell in row.getJSONArray("cells").objects()) {
            appendLine()
            val subject = cell.optString("subject")
            if (subject.isNotBlank()) appendLine("### $subject")
            appendLine(cell.getString("text"))
            for (source in cell.getJSONArray("sources").objects()) {
                appendLine(); appendLine("> ${source.getString("quote")}")
                appendLine("[${source.getString("title").replace("]", "\\]")}](<${source.getString("url")}>)")
            }
        }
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
            val heading = line.startsWith("#")
            val link = line.startsWith("[") && line.endsWith(">)")
            val value = when {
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
