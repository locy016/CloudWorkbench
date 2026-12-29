package cn.xux.cloudworkbench

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp


internal sealed interface ReplyPart {
    data class Lines(val text: String) : ReplyPart
    data class Code(val language: String, val body: String) : ReplyPart
    data class Table(val rows: List<List<String>>) : ReplyPart
    data object Rule : ReplyPart
}

private val tableDivider = Regex(""":?-{3,}:?""")
private val heading = Regex("""^(#{1,6})\s+(.+)""")
private val listEntry = Regex("""^([ \t]*)([-+*]|\d+[.)])\s+(?:\[([ xX])]\s+)?(.+)""")
private val inline = Regex("""!?\[[^\[\]\r\n]*]\((?:<[^<>\r\n]+>|[^\s<>()]+)\)|\*\*([^*\n]+)\*\*|`([^`\n]+)`""")

private fun cells(line: String) = line.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }

internal fun replyParts(source: String): List<ReplyPart> {
    val lines = source.replace("\r\n", "\n").split('\n')
    val parts = mutableListOf<ReplyPart>()
    var index = 0
    // Bound the number of Compose nodes for very long command output.
    while (index < lines.size) {
        if (parts.size >= 160) {
            parts.add(ReplyPart.Lines(lines.drop(index).joinToString("\n")))
            break
        }
        val line = lines[index++]
        val trimmed = line.trim()
        if (trimmed.isEmpty()) continue
        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            val fence = trimmed.takeWhile { it == trimmed.first() }
            val start = index
            while (index < lines.size && lines[index].trim() != fence) index++
            if (index == lines.size) {
                parts.add(ReplyPart.Lines(lines.drop(start - 1).joinToString("\n")))
                break
            }
            parts.add(ReplyPart.Code(trimmed.drop(fence.length).trim(), lines.subList(start, index).joinToString("\n")))
            index++
            continue
        }
        if (trimmed in setOf("---", "***", "___")) {
            parts.add(ReplyPart.Rule)
            continue
        }
        if (index < lines.size && '|' in line && '|' in lines[index] && line.length < 2000 &&
            lines[index].length < 500 && "\\|" !in line) {
            val header = cells(line)
            val divider = cells(lines[index])
            if (header.size in 2..8 && divider.size == header.size && divider.all { tableDivider.matches(it) }) {
                val rows = mutableListOf(header)
                index++
                while (index < lines.size && '|' in lines[index] && rows.size < 32) {
                    val next = lines[index]
                    if (next.length > 2000 || "\\|" in next) break
                    val row = cells(next)
                    if (row.size != header.size) break
                    rows.add(row)
                    index++
                }
                parts.add(ReplyPart.Table(rows))
                continue
            }
        }
        parts.add(ReplyPart.Lines(line))
    }
    return parts
}

internal fun richLine(line: String, messageId: String, openImage: (ConversationImageLink) -> Unit) = buildAnnotatedString {
    var start = 0
    for (match in inline.findAll(line)) {
        append(line.substring(start, match.range.first))
        when {
            match.groups[1] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(match.groupValues[1]) }
            match.groups[2] != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace,
                color = Accent, background = AccentSurface)) { append(match.groupValues[2]) }
            else -> {
                val token = match.value
                val url = token.substringAfter("](").dropLast(1).removeSurrounding("<", ">")
                val uri = runCatching { java.net.URI(url) }.getOrNull()
                if (uri?.scheme in setOf("https", "http") && !uri?.host.isNullOrBlank() && uri?.userInfo == null) {
                    val label = token.substringAfter('[').substringBefore(']').ifBlank { url }
                    withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = Accent,
                        textDecoration = TextDecoration.Underline)))) { append(label) }
                } else append(conversationImageLinks(token, messageId, openImage))
            }
        }
        start = match.range.last + 1
    }
    append(line.substring(start))
}

@Composable
private fun ReplyLine(line: String, messageId: String, openImage: (ConversationImageLink) -> Unit) {
    val title = heading.matchEntire(line)
    val entry = listEntry.matchEntire(line)
    val quoted = line.startsWith("> ")
    val text = title?.groupValues?.get(2) ?: entry?.groupValues?.get(4) ?: line.removePrefix("> ")
    val style = when (title?.groupValues?.get(1)?.length) {
        1 -> MaterialTheme.typography.titleLarge
        2 -> MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp)
        null -> MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 23.sp)
        else -> MaterialTheme.typography.titleMedium
    }
    Row(Modifier.padding(top = if (title != null) 5.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (entry != null) {
            val marker = entry.groupValues[2]
            val prefix = when (entry.groupValues[3]) {
                "x", "X" -> "✓"
                " " -> "□"
                else -> if (marker.first().isDigit()) marker else "•"
            }
            Text(prefix, Modifier.padding(start = (entry.groupValues[1].length.coerceAtMost(8) * 5).dp),
                color = Accent, fontWeight = FontWeight.Bold, lineHeight = 23.sp)
        }
        if (quoted) Box(Modifier.width(3.dp).height(22.dp).background(Accent))
        Text(richLine(text, messageId, openImage), style = style,
            fontWeight = if (title == null) null else FontWeight.SemiBold,
            color = if (quoted) Muted else Ink)
    }
}

@Composable
private fun ReplyTable(table: ReplyPart.Table, messageId: String, openImage: (ConversationImageLink) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("replyTable")) {
        val count = table.rows.first().size
        val cell = (maxWidth / count).coerceAtLeast(116.dp)
        Column(Modifier.horizontalScroll(rememberScrollState()).border(1.dp, Outline, MaterialTheme.shapes.small)) {
            table.rows.forEachIndexed { row, values ->
                if (row > 0) HorizontalDivider(Modifier.width(cell * count), color = Outline)
                Row(Modifier.background(if (row == 0) AccentSurface else MaterialTheme.colorScheme.surface)) {
                    values.forEach { value ->
                        Text(richLine(value, messageId, openImage), Modifier.width(cell).padding(10.dp),
                            color = if (row == 0) Accent else Ink,
                            fontWeight = if (row == 0) FontWeight.SemiBold else FontWeight.Normal,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ConversationReply(text: String, messageId: String, openImage: (ConversationImageLink) -> Unit) {
    val parts = remember(text) { replyParts(text) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    Column(Modifier.fillMaxWidth().testTag("richReply"), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        for (part in parts) when (part) {
            is ReplyPart.Lines -> ReplyLine(part.text, messageId, openImage)
            is ReplyPart.Rule -> HorizontalDivider(color = Outline)
            is ReplyPart.Table -> ReplyTable(part, messageId, openImage)
            is ReplyPart.Code -> Surface(color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                Column {
                    Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(part.language.ifBlank { "代码" }, Modifier.weight(1f), maxLines = 1, color = Muted,
                            style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = { clipboard.setText(AnnotatedString(part.body)) }) { Text("复制代码") }
                    }
                    Text(part.body, modifier = Modifier.horizontalScroll(rememberScrollState())
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                        fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 20.sp, softWrap = false)
                }
            }
        }
    }
}
