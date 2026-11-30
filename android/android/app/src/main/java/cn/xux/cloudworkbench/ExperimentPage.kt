package cn.xux.cloudworkbench

import androidx.core.net.toUri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val searchBanner = Brush.linearGradient(listOf(Color(0xFF102F5E), Accent, Color(0xFF166BD2)))
private val signalBlue = Color(0xFF6DD5FF)

@Composable internal fun ExperimentPage(search: ExperimentSearch, online: Boolean) {
    val job = search.job
    val state = job?.optString("state")
    val id = job?.optString("id")
    val active = job != null && state !in searchTerminalStates
    val result = job?.optJSONObject("result")
    var draft by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedUrl by rememberSaveable { mutableStateOf("") }
    var showTopics by rememberSaveable { mutableStateOf(false) }
    var source by remember { mutableStateOf<JSONObject?>(null) }
    val focus = LocalFocusManager.current
    val feed = search.topicFeed
    val generatedAt = feed?.optLong("generatedAt") ?: 0L
    val topics = feed?.optJSONArray("topics")?.objects().orEmpty().takeIf {
        System.currentTimeMillis() - generatedAt < 86400000L
    }.orEmpty()
    val selected = topics.firstOrNull { it.optString("url") == selectedUrl } ?: topics.firstOrNull()
    val topicMode = showTopics || job == null
    val query = draft ?: if (topicMode) selected?.optString("question").orEmpty() else ""
    val canSubmit = online && !active && query.isNotBlank()
    val pageScroll = rememberScrollState()
    val readerScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(id, online, search.cancelPending) { if (online && id != null) search.observe(id) }
    LaunchedEffect(online) { if (online) search.watchTopics() }
    LaunchedEffect(id, topicMode) { readerScroll.scrollTo(0) }
    fun submit(follow: Boolean) {
        focus.clearFocus(); search.start(query, follow); draft = null; showTopics = false
    }
    val composer: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(searchBanner).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.fillMaxWidth().heightIn(min = 66.dp), contentAlignment = Alignment.CenterStart) {
                LensDrawing(Modifier.align(Alignment.CenterEnd).size(102.dp, 66.dp))
                Text("智能搜索", fontSize = 32.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = Background)
            }
            TextField(value = query, onValueChange = { draft = it.take(1500) },
                modifier = Modifier.fillMaxWidth().testTag("searchQuery"),
                label = { Text(if (state == "done" && !topicMode) "继续提问" else "搜索问题") },
                placeholder = { Text(selected?.optString("hint") ?: "输入问题") }, minLines = 1, maxLines = 4,
                trailingIcon = if (query.isNotEmpty()) ({ IconButton({ draft = "" }) { Icon(Icons.Outlined.Close, "清空输入") } }) else null,
                shape = RoundedCornerShape(8.dp), colors = TextFieldDefaults.colors(
                    focusedContainerColor = Background, unfocusedContainerColor = Background, cursorColor = Accent,
                    focusedTextColor = Ink, unfocusedTextColor = Ink, focusedLabelColor = Accent,
                    unfocusedLabelColor = Muted, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
            if (topicMode && selected != null && !active) {
                val hint = selected.getString("hint")
                Row(Modifier.fillMaxWidth().clickable { draft = hint }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Lightbulb, null, Modifier.size(18.dp), tint = AccentSurface)
                    Text(hint, color = Background, style = MaterialTheme.typography.bodyMedium)
                }
            }
            ActionRow {
                Button({ submit(false) }, enabled = canSubmit, shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentSurface, contentColor = Ink,
                        disabledContainerColor = Color(0xFF315C93), disabledContentColor = Color(0xFFBBD0EF))) {
                    Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("搜索")
                }
                if (state == "done" && !topicMode) TextButton({ submit(true) }, enabled = canSubmit,
                    colors = ButtonDefaults.textButtonColors(contentColor = Background, disabledContentColor = Color(0xFFC4DBF7))) { Text("追问") }
                if (active) TextButton(search::cancel, enabled = !search.cancelPending,
                    colors = ButtonDefaults.textButtonColors(contentColor = Background)) { Text("取消搜索") }
            }
        }
    }
    val status = when {
        !online -> if (active) "连接恢复后将续接此任务" else "连接服务器后可搜索"
        search.cancelPending -> "正在确认取消"
        search.notice != null -> search.notice
        state == "loading" -> "正在读取原问题"
        state == "failed" -> job.optString("error", "检索失败")
        state == "cancelled" -> "搜索已取消"
        state == "checking" -> "正在核验引用"
        state == "searching" -> "正在检索网页"
        active -> "正在启动检索"
        else -> null
    }
    val reader: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (job != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    DeskTab("搜索结果", !topicMode) { showTopics = false }
                    DeskTab("热点选题", topicMode) { showTopics = true }
                }
                HorizontalDivider(color = Outline)
            }
            if (status != null) {
                if (active) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Accent, trackColor = Outline)
                Text(status, color = Accent, style = MaterialTheme.typography.titleSmall)
            }
            if (topicMode) {
                TopicList(topics, showTitle = job == null, stamp = generatedAt, status = feed?.optString("state"), online = online, selectedUrl = selected?.optString("url"),
                    onSource = { source = it }, onPick = { item ->
                        selectedUrl = item.getString("url"); draft = item.getString("question")
                        scope.launch { pageScroll.animateScrollTo(0) }
                    })
            } else {
                if (!active && job != null && !job.isNull("parent"))
                    TextButton({ search.previous() }, enabled = online) { Text("返回原问题") }
                if (result != null) SearchReport(result, job.optString("question")) { source = it }
                else job?.optString("question")?.takeIf { it.isNotBlank() }?.let { DeskHeading(it) }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Background)) {
        if (maxWidth >= 840.dp) {
            Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Column(Modifier.width(308.dp).verticalScroll(pageScroll)) { composer() }
                Column(Modifier.weight(1f).verticalScroll(readerScroll)) { reader() }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(pageScroll).padding(LocalPagePadding.current),
                verticalArrangement = Arrangement.spacedBy(20.dp)) { composer(); reader() }
        }
    }
    source?.let { SourceDetail(it) { source = null } }
}

@Composable private fun DeskTab(text: String, selected: Boolean, click: () -> Unit) {
    Column(Modifier.clickable(onClick = click).heightIn(min = 48.dp), verticalArrangement = Arrangement.Center) {
        Text(text, color = if (selected) Accent else Muted, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
        Spacer(Modifier.height(5.dp))
        Box(Modifier.size(22.dp, 3.dp).background(if (selected) Accent else Color.Transparent))
    }
}

@Composable private fun LensDrawing(modifier: Modifier) {
    Canvas(modifier) {
        val h = size.height
        val center = Offset(size.width * .54f, h * .49f)
        val fine = Color(0xFFA5D6FF)
        for (i in 0..8) {
            val x = size.width * i / 8
            drawLine(fine.copy(alpha = .23f), Offset(x, 0f), Offset(x,h))
        }
        for (i in 0..5) {
            val y = h*i/5
            drawLine(fine.copy(alpha = .23f), Offset(0f,y), Offset(size.width,y))
        }
        for (r in listOf(.17f,.3f,.43f)) drawCircle(fine, h*r, center, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        val tip = center + Offset(h*.30f,-h*.30f)
        drawLine(signalBlue, center, tip, 1.2.dp.toPx())
        drawCircle(signalBlue, 3.dp.toPx(), tip)
        drawCircle(Background, 2.dp.toPx(), center)
    }
}

@Composable private fun DeskHeading(text: String) {
    Text(text, fontSize = 26.sp, lineHeight = 35.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = Ink)
}

@Composable private fun TopicList(topics: List<JSONObject>, showTitle: Boolean, stamp: Long, status: String?, online: Boolean,
    selectedUrl: String?, onSource: (JSONObject) -> Unit, onPick: (JSONObject) -> Unit) {
    if (showTitle) DeskHeading("热点选题")
    val time = if (stamp > 0) SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(stamp)) else ""
    val caption = when {
        !online -> "离线" + if (topics.isNotEmpty()) " · $time 更新" else ""
        status == "unavailable" -> if (topics.isEmpty()) "暂未取得可核验的话题，可直接输入问题" else "$time 更新 · 暂未取得新话题"
        status == null || status == "refreshing" -> if (topics.isEmpty()) "Codex 正在检索近期新闻并核验来源…" else "$time 更新 · 正在整理新话题"
        else -> "$time 更新"
    }
    Text(caption, color = Muted, style = MaterialTheme.typography.bodySmall)
    topics.forEach { item ->
        Column(Modifier.fillMaxWidth().background(if (item.getString("url")==selectedUrl) Color(0xFFDFEBFC) else Background)
            .padding(horizontal = 14.dp)) {
            Column(Modifier.fillMaxWidth().clickable { onPick(item) }.padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(item.getString("category") + "   /   " + item.getString("date"), color = Accent, style = MaterialTheme.typography.labelMedium)
                Text(item.getString("headline"), fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Text(item.getString("question"), color = Muted)
            }
            TextButton({ onSource(item) }) { Text(item.getString("url").toUri().host.orEmpty() + "  ↗", color = Accent) }
        }
        HorizontalDivider(color = Outline)
    }
}

@Composable private fun SearchReport(result: JSONObject, question: String, onSource: (JSONObject) -> Unit) {
    val sources = result.getJSONArray("sources").objects()
    val columns = result.getJSONArray("columns")
    val rows = result.getJSONArray("rows").objects()
    val matched = sources.count { it.optString("status") == "matched" }
    Text(if (columns.length() > 0) "对比研究" else "检索摘要", color = Accent, fontWeight = FontWeight.Bold)
    DeskHeading(result.getString("title"))
    if (question.isNotBlank()) Text(question, color = Muted, style = MaterialTheme.typography.bodyMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.FactCheck, null, Modifier.size(18.dp), tint = Accent)
        Spacer(Modifier.width(8.dp)); Text("${sources.size} 条引用  ·  ${matched} 条已匹配原文", color = Accent, style = MaterialTheme.typography.labelLarge)
    }
    rows.forEach { row ->
        HorizontalDivider(color = Outline)
        Text(row.getString("label"), color = Muted, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
        val cells = row.getJSONArray("cells").objects()
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val across = (maxWidth / 230.dp).toInt().coerceIn(1, cells.size)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                cells.chunked(across).forEachIndexed { group, items ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items.forEachIndexed { pos, cell ->
                            val col = group * across + pos
                            Column(Modifier.weight(1f).background(Color.White, RoundedCornerShape(8.dp)).padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                if (columns.length() > 0) {
                                    Box(Modifier.size(30.dp, 3.dp).background(if (col % 2 == 0) Accent else Color(0xFF1294C9)))
                                    Text(columns.getString(col), fontSize = 19.sp, fontFamily = FontFamily.Serif,
                                        fontWeight = FontWeight.Bold, color = Ink)
                                }
                                Text(cell.getString("text"), fontSize = 16.sp, lineHeight = 25.sp, color = Ink)
                                val refs = cell.getJSONArray("refs")
                                if (refs.length() == 0) Text("缺少来源", color = Accent)
                                for (i in 0 until refs.length()) {
                                    val index = sources.indexOfFirst { it.getString("id") == refs.getString(i) }
                                    if (index >= 0) TextButton({ onSource(sources[index]) },
                                        contentPadding = PaddingValues(horizontal = 2.dp)) {
                                        Text("［${index + 1}］" + evidenceLabel(sources[index]), color = Accent)
                                    }
                                }
                            }
                        }
                        repeat(across-items.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
    if (sources.isNotEmpty()) {
        HorizontalDivider(color = Accent)
        Text("引用来源", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Accent)
        sources.forEachIndexed { index, item ->
            Row(Modifier.fillMaxWidth().clickable { onSource(item) }.heightIn(min = 50.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text((index + 1).toString().padStart(2,'0'), color = Accent, fontFamily = FontFamily.Monospace)
                Column(Modifier.weight(1f)) {
                    Text(item.getString("title"), color = Ink)
                    Text(item.getString("url").toUri().host.orEmpty(), color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.Outlined.ChevronRight, null, tint = Muted)
            }
        }
    }
}

private fun evidenceLabel(source: JSONObject) = when (source.optString("status")) {
    "matched" -> "引文与原文匹配"
    "unmatched" -> "原文未匹配此引文"
    else -> "原网页暂无法核验"
}

@Composable private fun SourceDetail(item: JSONObject, close: () -> Unit) {
    val uri = LocalUriHandler.current
    var error by remember(item) { mutableStateOf(false) }
    AlertDialog(onDismissRequest = close, containerColor = Background, title = { DeskHeading(item.getString("title")) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(evidenceLabel(item), color = Accent, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(3.dp, 28.dp).background(Accent))
                Text(item.getString("quote"), fontFamily = FontFamily.Serif, fontSize = 18.sp, lineHeight = 28.sp, color = Ink)
            }
            Text(item.getString("url"), color = Muted, style = MaterialTheme.typography.bodySmall)
            if (error) Text("设备无法打开此地址", color = Accent)
        } }, confirmButton = { TextButton({ runCatching { uri.openUri(item.getString("url")) }.onFailure { error = true } },
            enabled = item.getString("url").startsWith("https://")) { Text("打开原文", color = Accent) } },
        dismissButton = { TextButton(close) { Text("关闭", color = Muted) } })
}
