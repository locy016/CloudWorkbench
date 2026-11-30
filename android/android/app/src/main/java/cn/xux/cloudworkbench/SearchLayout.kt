package cn.xux.cloudworkbench

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONObject

internal data class SearchNode(
    val id: String, val type: String, val title: String, val row: JSONObject? = null,
    val cells: List<JSONObject> = emptyList(), val children: List<SearchNode> = emptyList(),
    val questions: List<String> = emptyList(), val value: Double = 0.0
) {
    val label: String get() = row?.optString("label").orEmpty()
    val replyKey: String get() = org.json.JSONArray(listOf(label) + cells.map { it.optString("subject") }).toString()
    val caption: String get() = title.ifBlank { label.ifBlank { children.firstOrNull()?.caption.orEmpty() } }
}

internal fun readSearchView(result: JSONObject, filter: String): SearchNode? {
    val rows = result.getJSONArray("rows").objects().associateBy { it.getString("label") }
    fun read(spec: JSONObject, id: String, depth: Int): SearchNode? {
        if (depth > 7) return null
        val type = spec.optString("type")
        val title = spec.optString("title")
        if (type in setOf("fact", "sources", "step")) {
            val row = rows[spec.optString("row")] ?: return null
            val subject = spec.optString("subject")
            val cells = row.getJSONArray("cells").objects().filter { subject.isBlank() || it.optString("subject") == subject }
            val label = row.getString("label")
            if (cells.isEmpty() || (listOf(title, label) + cells.flatMap { listOf(it.optString("subject"), it.getString("text")) })
                    .none { it.contains(filter, ignoreCase = true) }) return null
            val prompts = spec.optJSONArray("questions")
            return SearchNode(id, type, title, row, cells, questions = (0 until (prompts?.length() ?: 0)).map { prompts!!.getString(it) }, value = spec.optDouble("value", 0.0))
        }
        val children = when (type) {
            "sequence" -> spec.getJSONArray("rows").let { labels ->
                (0 until labels.length()).mapNotNull { i ->
                    val label = labels.getString(i)
                    read(JSONObject().put("type", "step").put("row", label), "$id/$label", depth + 1)
                }
            }
            "group", "beside", "choose", "bars" -> spec.getJSONArray("children").objects().mapIndexedNotNull { i, item ->
                read(item, "$id/$i", depth + 1)
            }
            else -> return null
        }
        val scale = if (type == "bars") spec.getJSONArray("children").objects().maxOf { it.getDouble("value") } else 0.0
        return if (children.isEmpty()) null else SearchNode(id, type, title, children = children, value = scale)
    }
    return result.optJSONObject("view")?.let { read(it, "root", 0) }
}

internal fun SearchNode.visibleChildren(choices: Map<String, String>): List<SearchNode> =
    if (type == "choose" && children.isNotEmpty()) listOf(children.find { it.id == choices[id] } ?: children.first()) else children

@Composable internal fun SearchLayout(
    node: SearchNode, choices: Map<String, String>, choose: (String, String) -> Unit,
    showHeading: Boolean = true, leaf: @Composable (SearchNode) -> Unit
) {
    if (node.row != null) { leaf(node); return }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showHeading && node.title.isNotBlank()) Text(node.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        when (node.type) {
            "bars" -> {
                val maximum = node.value.coerceAtLeast(0.000001)
                node.children.forEach { mark ->
                    LinearProgressIndicator(progress = { (mark.value / maximum).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(7.dp), color = Accent, trackColor = Outline)
                    leaf(mark)
                }
            }
            "choose" -> {
                val selected = node.visibleChildren(choices).first()
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    node.children.forEach { child ->
                        FilterChip(selected = child.id == selected.id, onClick = { choose(node.id, child.id) },
                            label = { Text(child.caption) })
                    }
                }
                SearchLayout(selected, choices, choose, showHeading = false, leaf = leaf)
            }
            "beside" -> BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth >= (node.children.size * 155).dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        node.children.forEach { Box(Modifier.weight(1f)) { SearchLayout(it, choices, choose, leaf = leaf) } }
                    }
                } else Column { node.children.forEach { SearchLayout(it, choices, choose, leaf = leaf) } }
            }
            else -> node.children.forEach { SearchLayout(it, choices, choose, leaf = leaf) }
        }
    }
}
