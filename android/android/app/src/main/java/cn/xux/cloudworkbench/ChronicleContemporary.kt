package cn.xux.cloudworkbench

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun TechnologyPanel(open: (HistoryTrail) -> Unit) {
    var selection by rememberSaveable { mutableIntStateOf(0) }
    val topics = TechnologyHistory.topics
    val trail = topics[selection].second
    Panel(Modifier.fillMaxWidth()) {
        Text("战后科技发展", color = Ink, style = MaterialTheme.typography.titleLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            topics.forEachIndexed { index, (label, _) ->
                FilterChip(selected = index == selection, onClick = { selection = index }, label = { Text(label) })
            }
        }
        Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { open(trail) }.padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(trail.span + " · " + trail.steps.size + " 个节点", style = MaterialTheme.typography.labelLarge, color = Accent)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(trail.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Ink)
                Icon(Icons.Outlined.ChevronRight, "查看科技轨迹", tint = Accent)
            }
            HistoryParagraph(trail.introduction, Muted)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ChronicleDailyPanel() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val batches by ChronicleDaily.batches.collectAsState()
    val failures by ChronicleDaily.failures.collectAsState()
    val loading by ChronicleDaily.loading.collectAsState()
    var topic by rememberSaveable { mutableStateOf(DailyTopic.World) }
    var more by rememberSaveable(topic) { mutableStateOf(false) }
    LaunchedEffect(context) {
        ChronicleDaily.load(context)
        while (true) {
            ChronicleDaily.refresh(context)
            delay(3_600_000)
        }
    }
    val sources = DailySource.entries.filter { it.topic == topic }
    val rows = sources.flatMap { source -> batches[source]?.items.orEmpty().map { source to it } }
        .sortedByDescending { it.second.date }.distinctBy { it.second.url }
    val fmt = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault()) }
    val checked = sources.mapNotNull { batches[it] }.filterNot { it.bundled }.minOfOrNull { it.checked }
    val unavailable = sources.filter { it in failures }
    val status = when {
        unavailable.size == sources.size -> "来源暂未连通 · 显示已收录条目"
        unavailable.isNotEmpty() -> "部分来源暂未连通"
        sources.any { batches[it]?.bundled == true } -> "含版本收录资料"
        checked != null -> "最近核对 " + fmt.format(Instant.ofEpochMilli(checked))
        else -> "正在读取资料"
    }
    Panel(Modifier.fillMaxWidth().testTag("dailyPanel")) {
        val topics = @Composable {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DailyTopic.entries.forEach { option ->
                    FilterChip(selected = option == topic, onClick = { topic = option }, label = { Text(option.label) })
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val inline = maxWidth >= 540.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("每日动态", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Ink)
                    if (inline) topics()
                    TextButton(enabled = !loading, onClick = { scope.launch { ChronicleDaily.refresh(context, force = true) } }) {
                        Text(if (loading) "正在刷新" else "刷新动态")
                    }
                }
                if (!inline) topics()
            }
        }
        val lead = rows.firstOrNull()
        if (lead != null) DailyEntry(lead.first, lead.second, showDate = true)
        else if (!loading && batches.isNotEmpty()) Text("此主题暂无条目", color = Muted)
        HorizontalDivider(color = Outline)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val statusText = @Composable {
                Text(status, style = MaterialTheme.typography.bodySmall, color = if (unavailable.isEmpty()) Muted else Amber)
            }
            val archive = @Composable {
                if (rows.isNotEmpty()) TextButton(onClick = { more = true }) { Text("查看全部 ${rows.size} 条") }
            }
            if (maxWidth >= 355.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.weight(1f)) { statusText() }
                    archive()
                }
            } else {
                Column(Modifier.padding(top = 8.dp)) {
                    statusText()
                    archive()
                }
            }
        }
    }
    if (more) HistoryDialog("${topic.label} · 全部动态", { more = false }, maxWidth = 680.dp) {
        if (unavailable.isNotEmpty()) Text(unavailable.joinToString("、") { it.label } + "暂未连通，显示已收录条目。",
            style = MaterialTheme.typography.bodySmall, color = Amber)
        rows.groupBy { it.second.date }.forEach { (date, entries) ->
            Text(date, Modifier.padding(top = 6.dp), color = Accent, style = MaterialTheme.typography.titleSmall)
            entries.forEach { (source, item) ->
                HorizontalDivider(color = Outline)
                DailyEntry(source, item, showDate = false)
            }
        }
    }
}

@Composable private fun DailyEntry(source: DailySource, item: DailyItem, showDate: Boolean) {
    val uri = LocalUriHandler.current
    var badLink by remember(item.url) { mutableStateOf(false) }
    val kind = when {
        item.url.startsWith("https://modelscope.cn/models/") -> "魔搭仓库更新"
        item.url.startsWith("https://huggingface.co/") -> "Hugging Face 仓库创建"
        source == DailySource.GoogleAI -> "厂商动态"
        else -> null
    }
    val title = if (source.topic == DailyTopic.Models && source != DailySource.GoogleAI)
        item.title.substringAfter('/') else item.title
    val summary = item.summary.replace("\uFFFC", "").trim()
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "阅读原文") {
        badLink = runCatching { uri.openUri(item.url) }.isFailure
    }.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(listOfNotNull(item.date.takeIf { showDate }, source.label, kind).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = if (showDate) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                color = Ink)
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(18.dp), tint = Accent)
        }
        if (summary.isNotBlank() && summary != item.title) {
            Text(summary, style = MaterialTheme.typography.bodyMedium, lineHeight = 24.sp, color = Muted,
                maxLines = if (showDate) 2 else Int.MAX_VALUE, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        if (badLink) Text("无法打开原文", style = MaterialTheme.typography.bodySmall, color = Amber)
    }
}
