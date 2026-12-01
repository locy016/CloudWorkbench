package cn.xux.cloudworkbench

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject

@Composable
internal fun SearchProcess(job: JSONObject, online: Boolean, cancelling: Boolean, notice: String?, cancel: () -> Unit) {
    val state = job.optString("state")
    val running = state !in searchTerminalStates
    val progress = job.optJSONObject("progress")
    val total = progress?.optInt("total") ?: 0
    val checked = progress?.optInt("completed") ?: 0
    val label = when {
        state == "failed" -> job.optString("error").ifBlank { "检索失败" }
        state == "cancelled" -> "搜索已取消"
        !online -> "连接恢复后将续接此任务"
        cancelling -> "正在确认取消"
        notice != null -> notice
        state == "loading" -> "正在读取原问题"
        state == "checking" -> if (total > 0) "正在核验引用 · $checked / $total" else "正在整理搜索结果"
        state == "searching" -> "正在检索网页"
        else -> "正在启动搜索"
    }
    val question = job.optString("question")
    if (question.isNotBlank()) Text(question, color = Ink, style = MaterialTheme.typography.titleLarge)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (running && online) CircularProgressIndicator(Modifier.size(18.dp), color = Accent, strokeWidth = 2.dp)
        AnimatedContent(label, label = "任务进度") { current ->
            Text(current, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Accent, fontWeight = FontWeight.SemiBold)
        }
    }
    val findings = progress?.optJSONArray("findings")?.objects().orEmpty()
    if (findings.isNotEmpty()) {
        Text("阶段发现", color = Muted, style = MaterialTheme.typography.labelMedium)
        findings.forEach { finding ->
            Column(Modifier.fillMaxWidth().background(Color.White.copy(alpha = .52f), RoundedCornerShape(12.dp))
                .padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(finding.getString("heading"), color = Accent, style = MaterialTheme.typography.titleMedium)
                Text(finding.getString("text"), color = Ink, style = MaterialTheme.typography.bodyLarge)
                Text(finding.getString("title") + " · “" + finding.getString("quote") + "”",
                    color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (findings.isEmpty()) progress?.optJSONObject("hotTopic")?.let { lead ->
        val label = if (lead.optString("kind") == "feed") "选题来源" else "选题原文"
        Text(label + " · " + lead.optString("date"), color = Muted, style = MaterialTheme.typography.labelMedium)
        Text(lead.getString("title"), color = Accent, style = MaterialTheme.typography.titleMedium)
        lead.optString("quote").takeIf { it.isNotBlank() }?.let {
            Text(it, color = Ink, style = MaterialTheme.typography.bodyMedium)
        }
    }
    val queries = progress?.optJSONArray("queries")
    if (queries != null && queries.length() > 0) {
        Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("检索词", color = Muted, style = MaterialTheme.typography.labelMedium)
            for (i in (queries.length() - (if (findings.isEmpty()) 4 else 1)).coerceAtLeast(0) until queries.length()) {
                Text(queries.getString(i), color = Ink, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    val excerpts = progress?.optJSONArray("excerpts")?.objects().orEmpty().takeLast(3)
    if (findings.isEmpty() && excerpts.isNotEmpty()) {
        Text("已核验的网页摘录", color = Muted, style = MaterialTheme.typography.labelMedium)
        excerpts.forEach { excerpt ->
            Column(Modifier.fillMaxWidth().background(Color.White.copy(alpha = .45f), RoundedCornerShape(12.dp)).padding(12.dp)) {
                Text(excerpt.getString("title"), color = Accent, style = MaterialTheme.typography.labelLarge)
                Text(excerpt.getString("quote"), color = Ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (running && state != "loading") OutlinedButton(cancel, enabled = !cancelling) { Text("取消搜索") }
}
