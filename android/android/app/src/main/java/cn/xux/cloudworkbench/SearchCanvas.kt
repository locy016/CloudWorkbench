package cn.xux.cloudworkbench

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneOffset

internal data class Citation(val id: String, val sourceId: String, val report: EventReport, val text: String, val field: String)
internal data class CanvasCell(val label: String, val refs: List<String>)
internal data class MatrixRow(val label: String, val values: Map<String, String>)
internal data class BoundClaim(val text: String, val citations: List<Citation>)
internal data class CanvasBlock(val id: String, val kind: String, val title: String, val cells: List<CanvasCell>,
    val rows: List<MatrixRow> = emptyList())
internal data class SearchDocument(val title: String, val planner: String, val queries: List<String>, val lead: List<String>,
    val blocks: List<CanvasBlock>, val evidence: Map<String, Citation>, val openSources: Set<String>, val pageId: String?,
    val beginner: List<BoundClaim>, val detailed: List<BoundClaim>)

private fun JSONArray.strings() = (0 until length()).map(::getString)
internal fun parseSearchDocument(doc: JSONObject, reports: Map<String, EventReport>): SearchDocument {
    val evidence = doc.getJSONArray("evidence").objects().associate {
        val id = it.getString("id")
        val source = it.getString("source_id")
        id to Citation(id, source, reports.getValue(source), it.getString("text"), it.getString("field"))
    }
    fun refs(array: JSONArray) = array.strings().also { ids -> require(ids.all(evidence::containsKey)) }
    val blocks = doc.getJSONArray("blocks").objects().filter { it.getString("kind") in setOf("matrix", "timeline", "steps", "explorer", "chart") }.map {
        CanvasBlock(it.getString("id"), it.getString("kind"), it.getString("title"), it.getJSONArray("cells").objects().map { cell ->
            CanvasCell(cell.getString("label"), refs(cell.getJSONArray("refs")))
        }, it.optJSONArray("rows")?.objects().orEmpty().map { row ->
            val values = row.getJSONObject("values")
            MatrixRow(row.getString("label"), values.keys().asSequence().associateWith { key ->
                values.getString(key).also { id -> require(evidence.containsKey(id)) }
            })
        })
    }
    fun claims(key: String) = doc.optJSONObject("synthesis")?.optJSONArray(key)?.objects().orEmpty().map { claim ->
        BoundClaim(claim.getString("text"), claim.getJSONArray("support").objects().map { support ->
            val cite = evidence.getValue(support.getString("ref"))
            val quote = support.getString("quote")
            require(quote.isNotBlank() && cite.text.contains(quote))
            cite.copy(text = quote)
        }.also { require(it.isNotEmpty()) })
    }
    return SearchDocument(doc.getString("title"), doc.getString("planner"), doc.getJSONArray("queries").strings(),
        refs(doc.getJSONArray("lead")), blocks, evidence, doc.getJSONArray("openSourceIds").strings().toSet(),
        doc.optString("pageId").takeIf { it.isNotEmpty() }, claims("beginner"), claims("detailed"))
}

@Composable
internal fun SearchCanvas(page: EventPage, doc: SearchDocument, openReader: (NewsArticle) -> Unit,
    openOriginal: (String) -> Unit, follow: (String) -> Unit) {
    var recent by rememberSaveable { mutableStateOf(false) }
    var openFirst by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf("") }
    var pinned by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var inspected by remember { mutableStateOf<Citation?>(null) }
    var details by rememberSaveable { mutableStateOf(false) }
    var ask by rememberSaveable { mutableStateOf(false) }
    var question by rememberSaveable { mutableStateOf("") }
    var professional by rememberSaveable { mutableStateOf(false) }
    var export by rememberSaveable { mutableStateOf(false) }
    val cutoff = remember { Instant.now().atZone(ZoneOffset.UTC).minusYears(1).toInstant().toString() }
    fun citations(ids: List<String>): List<Citation> {
        val values = ids.mapNotNull(doc.evidence::get).filter { !recent || it.report.article.time?.let { time -> time >= cutoff } == true }
        return if (openFirst) values.sortedByDescending { it.sourceId in doc.openSources } else values
    }
    val pinBlock = CanvasBlock("pins", "matrix", "固定对比", pinned.mapNotNull(doc.evidence::get).map {
        CanvasCell(it.report.article.publisher, listOf(it.id))
    })
    val all = if (pinBlock.cells.isEmpty()) doc.blocks else listOf(pinBlock) + doc.blocks
    val blocks = all.map { block -> block.copy(cells = block.cells.map { cell -> cell.copy(refs = citations(cell.refs).map { it.id }) }
        .filter { it.refs.isNotEmpty() }.let { cells ->
            if (openFirst) cells.sortedByDescending { c -> c.refs.any { doc.evidence.getValue(it).sourceId in doc.openSources } } else cells
        }, rows = block.rows.map { row -> row.copy(values = row.values.filterValues { citations(listOf(it)).isNotEmpty() }) }) }.filter { it.cells.isNotEmpty() }
    val active = blocks.find { it.id == chosen } ?: blocks.firstOrNull()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(doc.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = { details = !details }) { Text("检索详情") }
            TextButton(onClick = { ask = true }) { Text("继续追问") }
            TextButton(onClick = { export = true }) { Text("导出") }
        }
        if (details) {
            Text(doc.queries.joinToString("  /  "), style = MaterialTheme.typography.bodyMedium)
            val planner = when (doc.planner) { "model" -> "模型编排"; "pending" -> "正在细化页面"; else -> "规则编排" }
            Text("$planner · ${page.progress}\n${page.coverage}", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        val leads = citations(doc.lead).ifEmpty { blocks.firstOrNull()?.cells?.firstOrNull()?.refs?.let(::citations).orEmpty() }
        val claims = (if (professional) doc.detailed.ifEmpty { doc.beginner } else doc.beginner.ifEmpty { doc.detailed })
            .filter { c -> c.citations.all { citations(listOf(it.id)).isNotEmpty() } }
        if (claims.isNotEmpty() || leads.isNotEmpty()) {
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = AccentSurface) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (claims.isEmpty()) {
                        Text("核心摘录", color = Accent, style = MaterialTheme.typography.labelLarge)
                        leads.take(1).forEach { cite -> EvidenceText(cite, { inspected = it }) }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("综合结论", Modifier.weight(1f), color = Accent, style = MaterialTheme.typography.titleMedium)
                            if (doc.detailed.isNotEmpty()) TextButton(onClick = { professional = !professional }) {
                                Text(if (professional) "切回入门视角" else "切换专业视角")
                            }
                        }
                        claims.forEach { claim ->
                            Text(claim.text, style = MaterialTheme.typography.bodyLarge)
                            Row(Modifier.horizontalScroll(rememberScrollState())) {
                                claim.citations.forEachIndexed { i, cite ->
                                    TextButton(onClick = { inspected = cite }) { Text("[${i + 1}] ${cite.report.article.publisher}") }
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(recent, { recent = !recent }, label = { Text("只看近一年") })
            FilterChip(openFirst, { openFirst = !openFirst }, label = { Text("开源优先") })
            Text("${page.publisherCount} 家来源 · ${page.reportCount} 条资料", Modifier.align(Alignment.CenterVertically), color = Muted)
        }
        if (blocks.isEmpty()) {
            Text(if (recent) "当前证据中没有近一年内带日期的资料。" else if (page.complete) "未找到足够的相关资料，可调整问题继续搜索。"
                else "正在从不同来源整理证据…", color = Muted)
        } else {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                blocks.forEach { b ->
                    FilterChip(active?.id == b.id, { chosen = b.id }, label = { Text(b.title) })
                }
            }
            if (active != null) key(active.id) {
                when (active.kind) {
                    "matrix" -> EvidenceMatrix(active, doc.evidence) { inspected = it }
                    "chart" -> CoverageChart(active, doc.evidence) { inspected = it }
                    "steps" -> CheckSteps(active, doc.evidence) { inspected = it }
                    else -> EvidenceExplorer(active, doc.evidence) { inspected = it }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    if (export) ExportSearch(page, doc, blocks, professional, recent) { export = false }
    inspected?.let { cite ->
        val a = cite.report.article
        AlertDialog(onDismissRequest = { inspected = null }, title = { Text(a.publisher) },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(a.title, style = MaterialTheme.typography.titleMedium)
                Text(cite.field, color = Accent)
                Text(cite.text)
                Text(listOfNotNull(cite.report.publisherHost ?: a.link?.let { Uri.parse(it).host }, a.time?.take(10),
                    cite.report.via.joinToString(" · ")).joinToString(" · "), color = Muted)
                if (a.readerId != null) TextButton(onClick = { inspected = null; openReader(a) }) { Text("查看原文") }
                a.link?.let { OpenNewsOriginalLink(it, open = openOriginal) }
            } }, confirmButton = { TextButton(onClick = {
                pinned = ArrayList(if (cite.id in pinned) pinned - cite.id else (pinned + cite.id).takeLast(3))
                if (pinned.isNotEmpty()) chosen = "pins"
                inspected = null
            }) { Text(if (cite.id in pinned) "取消固定" else "固定对比") } },
            dismissButton = { TextButton(onClick = { inspected = null }) { Text("返回页面") } })
    }
    if (ask) AlertDialog(onDismissRequest = { ask = false }, title = { Text("围绕当前主题追问") },
        text = { OutlinedTextField(question, { question = it.take(100) }, label = { Text("还想了解什么") }) },
        confirmButton = { TextButton(enabled = question.isNotBlank(), onClick = { ask = false; follow(question.trim()); question = "" }) { Text("生成新视角") } },
        dismissButton = { TextButton(onClick = { ask = false }) { Text("取消") } })
}

@Composable
private fun EvidenceText(cite: Citation, inspect: (Citation) -> Unit) {
    Text(cite.text, style = MaterialTheme.typography.bodyMedium, maxLines = 5,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    TextButton(onClick = { inspect(cite) }, contentPadding = PaddingValues(horizontal = 4.dp)) {
        Text("出处 · ${cite.report.article.publisher}", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun EvidenceMatrix(block: CanvasBlock, refs: Map<String, Citation>, inspect: (Citation) -> Unit) {
    var metadata by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var hidden by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    Row {
        TextButton(onClick = { metadata = !metadata }) { Text(if (metadata) "切换到原文要点" else "切换到出处与时间") }
        if (block.rows.isNotEmpty()) TextButton(onClick = { editing = !editing }) { Text("调整维度") }
    }
    if (editing) Row(Modifier.horizontalScroll(rememberScrollState())) {
        block.rows.forEach { row -> FilterChip(row.label !in hidden, {
            hidden = ArrayList(if (row.label in hidden) hidden - row.label else hidden + row.label)
        }, label = { Text(row.label) }) }
    }
    if (block.rows.isNotEmpty() && !metadata) {
        Column(Modifier.horizontalScroll(rememberScrollState()).background(AccentSurface, RoundedCornerShape(12.dp)).padding(10.dp)) {
            Row {
                Text("核对维度", Modifier.width(90.dp), color = Muted)
                block.cells.forEach { Text(it.label, Modifier.width(216.dp), style = MaterialTheme.typography.titleMedium, color = Accent) }
            }
            block.rows.filter { it.label !in hidden }.forEach { row ->
                HorizontalDivider(Modifier.padding(vertical = 7.dp))
                Row {
                    Text(row.label, Modifier.width(90.dp), style = MaterialTheme.typography.labelLarge)
                    block.cells.forEach { cell ->
                        Column(Modifier.width(216.dp).padding(end = 8.dp)) {
                            val cite = row.values[cell.label]?.let(refs::get)
                            if (cite == null) Text("资料未说明", color = Muted) else EvidenceText(cite, inspect)
                        }
                    }
                }
            }
        }
        return
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        block.cells.forEach { cell ->
            Column(Modifier.width(224.dp).background(AccentSurface, RoundedCornerShape(14.dp)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(cell.label, style = MaterialTheme.typography.titleMedium, color = Accent)
                HorizontalDivider()
                cell.refs.take(3).forEach { id ->
                    val cite = refs.getValue(id)
                    if (metadata) {
                        Text(cite.report.article.time?.take(10) ?: "来源未提供日期")
                        TextButton(onClick = { inspect(cite) }) { Text(cite.report.article.publisher) }
                    } else EvidenceText(cite, inspect)
                }
            }
        }
    }
}

@Composable
private fun EvidenceExplorer(block: CanvasBlock, refs: Map<String, Citation>, inspect: (Citation) -> Unit) {
    var selected by rememberSaveable { mutableStateOf("") }
    val current = block.cells.find { it.label == selected } ?: block.cells.first()
    val timeline = block.kind == "timeline"
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        block.cells.forEach { cell ->
            FilterChip(current.label == cell.label, { selected = cell.label }, label = {
                Text(if (timeline) cell.label else cell.label.take(28), maxLines = 1)
            })
        }
    }
    Panel(Modifier.fillMaxWidth()) {
        Text(current.label, style = MaterialTheme.typography.titleMedium)
        current.refs.forEach { EvidenceText(refs.getValue(it), inspect) }
    }
}

@Composable
private fun CoverageChart(block: CanvasBlock, refs: Map<String, Citation>, inspect: (Citation) -> Unit) {
    var selected by rememberSaveable { mutableStateOf("") }
    val max = block.cells.maxOf { it.refs.size }
    block.cells.forEach { day ->
        TextButton(onClick = { selected = day.label }, modifier = Modifier.fillMaxWidth()) {
            Text(day.label)
            LinearProgressIndicator(progress = { day.refs.size.toFloat() / max }, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
            Text("${day.refs.size} 条")
        }
    }
    val day = block.cells.find { it.label == selected } ?: block.cells.last()
    Panel(Modifier.fillMaxWidth()) {
        Text(day.label, style = MaterialTheme.typography.titleMedium)
        day.refs.forEach { EvidenceText(refs.getValue(it), inspect) }
    }
}

@Composable
private fun CheckSteps(block: CanvasBlock, refs: Map<String, Citation>, inspect: (Citation) -> Unit) {
    var done by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    Text("已核对 ${block.cells.count { it.label in done }}/${block.cells.size}", color = Accent)
    block.cells.forEach { cell ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(cell.label in done, { checked -> done = ArrayList(if (checked) done + cell.label else done - cell.label) })
            Column {
                Text(cell.label, style = MaterialTheme.typography.titleMedium)
                EvidenceText(refs.getValue(cell.refs.first()), inspect)
            }
        }
    }
}
