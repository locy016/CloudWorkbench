package cn.xux.cloudworkbench

import androidx.core.net.toUri
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

@Composable internal fun ExperimentPage(search: ExperimentSearch, online: Boolean) {
    val job = search.job
    val id = job?.optString("id")
    val state = job?.optString("state")
    val active = job != null && state !in searchTerminalStates
    val result = job?.optJSONObject("result")
    val feed = search.topicFeed
    val generated = feed?.optLong("generatedAt") ?: 0L
    val topics = feed?.optJSONArray("topics")?.objects().orEmpty().takeIf {
        System.currentTimeMillis() - generated < 86400000L
    }.orEmpty()
    var draft by rememberSaveable { mutableStateOf<String?>(null) }
    var selection by rememberSaveable { mutableStateOf("") }
    var topicDetail by rememberSaveable { mutableStateOf<String?>(null) }
    var reportOpen by rememberSaveable { mutableStateOf(false) }
    var openOnCompletion by rememberSaveable { mutableStateOf<String?>(null) }
    var source by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = topics.firstOrNull { it.optString("url") == selection } ?: topics.firstOrNull()
    val query = if (active) job.optString("question") else draft ?: selected?.optString("question").orEmpty()
    val focus = LocalFocusManager.current
    val backdrop = rememberSearchBackdrop()
    LaunchedEffect(id, online, search.cancelPending) { if (online && id != null) search.observe(id) }
    LaunchedEffect(online) { if (online) search.watchTopics() }
    LaunchedEffect(id, state) {
        if (active && id != null) openOnCompletion = id
        if (state == "done" && openOnCompletion == id) {
            reportOpen = true
            openOnCompletion = null
        }
    }
    fun choose(item: JSONObject, key: String) {
        selection = item.getString("url")
        draft = item.getString(key)
        topicDetail = null
    }
    fun submit(follow: Boolean) {
        focus.clearFocus()
        search.start(query, follow)
        openOnCompletion = search.job?.optString("id")
        draft = ""
        reportOpen = false
    }
    val status = when {
        !online && active -> "连接恢复后将续接此任务"
        !online -> "连接服务器后可搜索"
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
    val covered = reportOpen || topicDetail != null || source != null
    val stageBlur by animateDpAsState(if (covered) 10.dp else 0.dp, tween(230), label = "阅读景深")
    val arrival = remember { Animatable(0f) }
    LaunchedEffect(Unit) { arrival.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }
    var editing by remember { mutableStateOf(false) }
    val focusGlow by animateColorAsState(if (editing) Accent.copy(alpha=.60f) else Color.White.copy(alpha=.42f),
        tween(160), label = "输入焦点")
    BoxWithConstraints(Modifier.fillMaxSize().blur(stageBlur)) {
        SearchSky(backdrop, Modifier.matchParentSize())
        val inset = if (maxWidth < 420.dp) 12.dp else 24.dp
        val compact = maxHeight < 430.dp
        val showSearchIcon = maxWidth > 420.dp
        val dockHeight = (maxHeight * .30f).coerceAtMost(268.dp)
        if (maxHeight >= 285.dp) {
            KeywordMap(topics, selected?.optString("url"), active, { if (!active) choose(it,"question") },
                Modifier.align(Alignment.TopCenter).widthIn(max = 850.dp).fillMaxWidth()
                    .height((maxHeight * .36f).coerceAtMost(315.dp)).padding(horizontal = inset))
        }
        Column(Modifier.align(Alignment.Center).widthIn(max = 860.dp).fillMaxWidth().padding(horizontal = inset),
            horizontalAlignment = Alignment.CenterHorizontally) {
            FrostedPane(backdrop, Modifier.fillMaxWidth().graphicsLayer {
                alpha = arrival.value
                translationY = (1f - arrival.value) * 14.dp.toPx()
            }.border(1.dp, focusGlow, RoundedCornerShape(23.dp))) {
                Row(Modifier.fillMaxWidth().padding(7.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextField(value = query, onValueChange = { draft = it.take(1500) }, readOnly = active,
                        modifier = Modifier.weight(1f).testTag("searchQuery").onFocusChanged { editing = it.isFocused },
                        leadingIcon = if (showSearchIcon) ({ Icon(Icons.Outlined.Search, null, tint = Color(0xFFD5F2FF)) }) else null,
                        placeholder = { Text("输入搜索问题", maxLines = 1, color = Color(0xFFDAE9FA)) }, maxLines = if (compact) 1 else 2,
                        trailingIcon = if (!active && query.isNotEmpty()) ({
                            IconButton({ draft = "" }) { Icon(Icons.Outlined.Close, "清空输入", Modifier.size(18.dp)) }
                        }) else null,
                        colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent, focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                            focusedTrailingIconColor = Color.White, unfocusedTrailingIconColor = Color(0xFFDBEBFF), focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent, cursorColor = Color.White))
                    if (state == "done" && !draft.isNullOrBlank()) TextButton({ submit(true) }, enabled = online, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text("追问") }
                    Button(onClick = { if (active) search.cancel() else submit(false) },
                        enabled = if (active) !search.cancelPending else online && query.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(disabledContainerColor = Color(0x554B82BD),
                            disabledContentColor = Color(0xFFB9D2EA)),
                        shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
                        AnimatedContent(active, transitionSpec = {
                            (fadeIn(tween(160)) + slideInVertically { it/3 }) togetherWith fadeOut(tween(100))
                        }, label = "搜索操作") { running -> Text(if (running) "取消搜索" else "搜索", maxLines = 1) }
                    }
                }
            }
            if (status != null || result != null || (!active && job != null && !job.isNull("parent")))
                Row(Modifier.padding(top = 7.dp).background(Color.White.copy(alpha = .68f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (active) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                status?.let { Text(it, color = Ink, style = MaterialTheme.typography.labelMedium) }
                if (result != null) TextButton({ focus.clearFocus(); reportOpen = true }) {
                    Icon(Icons.Outlined.Article, null, Modifier.size(16.dp)); Spacer(Modifier.width(5.dp)); Text("查看搜索结果")
                }
                if (!active && job != null && !job.isNull("parent")) TextButton({
                    search.previous(); openOnCompletion = search.job?.optString("id")
                }, enabled = online) { Text("返回原问题") }
            }
        }
        if (!compact || maxHeight >= 360.dp) {
            FrostedPane(backdrop, Modifier.align(Alignment.BottomCenter).widthIn(max = 960.dp).fillMaxWidth()
                .padding(start = inset, end = inset, bottom = if (compact) 6.dp else 16.dp).graphicsLayer {
                    val step = ((arrival.value - .14f)/.86f).coerceIn(0f,1f)
                    translationY = (1f - step) * 24.dp.toPx()
                    alpha = step
                }) {
                TopicDock(topics, feed?.optString("state"), generated, online, selected?.optString("url"),
                    Modifier.heightIn(max = dockHeight)) { focus.clearFocus(); topicDetail = it.toString() }
            }
        }
    }
    ReadingWindow(result.takeIf { reportOpen }, "搜索结果", "关闭结果", source != null, { reportOpen = false }) { report ->
        SearchReport(report, job?.optString("question").orEmpty()) { source = it.toString() }
    }
    ReadingWindow(topicDetail, "热点选题", "关闭话题", source != null, { topicDetail = null }) { raw ->
        val item = remember(raw) { JSONObject(raw) }
        Text(item.getString("category") + "   ·   " + item.getString("date"), color = Accent)
        DeskHeading(item.getString("headline"))
        Text(item.getString("question"), color = Ink)
        Button({ choose(item,"question") }, enabled = !active) { Text("使用这个问题") }
        HorizontalDivider(color = Outline)
        Text("延伸提问", fontWeight = FontWeight.Bold, color = Muted)
        TextButton({ choose(item,"hint") }, enabled = !active) { Text(item.getString("hint")) }
        TextButton({ source = raw }) { Text("查看来源  ·  " + item.getString("url").toUri().host.orEmpty()) }
    }
    SourceDetail(source) { source = null }
}

@Composable private fun TopicDock(topics: List<JSONObject>, status: String?, generated: Long, online: Boolean,
    selected: String?, modifier: Modifier, onOpen: (JSONObject) -> Unit) {
    Column(modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("热点选题", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
            val time = if (generated > 0L) SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(generated)) else ""
            Text(if (!online) "离线" else if (status == "refreshing") "更新中" else if (status == "unavailable") "更新暂不可用"
                else if (time.isNotBlank()) "$time 更新" else "", style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
        if (topics.isEmpty()) Text(if (!online) "连接后可获取话题" else if (status == "unavailable") "暂未取得可核验的话题"
            else "正在整理近期新闻…", Modifier.padding(vertical = 8.dp), color = Color.White)
        else LazyColumn {
            items(topics, key = { it.getString("url") }) { item ->
                val selectedTint by animateColorAsState(if (item.optString("url") == selected)
                    Color.White.copy(alpha=.18f) else Color.Transparent, label="选题高亮")
                Row(Modifier.animateItem().fillMaxWidth().heightIn(min = 48.dp)
                    .background(selectedTint, RoundedCornerShape(10.dp)).clickable { onOpen(item) }
                    .padding(horizontal=6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(6.dp).background(if (item.optString("url") == selected) Color(0xFF7AD6FF) else Color(0xFF84ABDD), CircleShape))
                    Text(item.getString("headline"), Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Medium, color = Color.White)
                    Text(item.getString("category"), style = MaterialTheme.typography.labelSmall, color = Color.White)
                    Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), tint = Color(0xFFAEDBFF))
                }
            }
        }
    }
}

@Composable private fun <T : Any> ReadingWindow(item: T?, label: String, dismissLabel: String, covered: Boolean,
    dismiss: () -> Unit, content: @Composable ColumnScope.(T) -> Unit) {
    var previous by remember { mutableStateOf<T?>(null) }
    val motion = remember { Animatable(0f) }
    SideEffect { if (item != null) previous = item }
    LaunchedEffect(item != null) {
        motion.animateTo(if (item != null) 1f else 0f, tween(if (item != null) 270 else 170, easing = FastOutSlowInEasing))
        if (item == null) previous = null
    }
    val displayed = item ?: previous ?: return
    val blur by animateDpAsState(if (covered) 8.dp else 0.dp, tween(220), label = "下层窗口虚化")
    val depth by animateFloatAsState(if (covered) .97f else 1f, tween(220), label = "窗口层级")
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) {
            window?.setWindowAnimations(0)
            window?.setDimAmount(0f)
            onDispose { }
        }
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = motion.value }
                .background(Color(0x24203E70)).pointerInput(dismiss) { detectTapGestures { dismiss() } })
            Surface(Modifier.padding(16.dp).widthIn(max = 810.dp).fillMaxWidth().heightIn(max = maxHeight * .86f)
                .graphicsLayer {
                    alpha = motion.value
                    scaleX = (.96f + .04f * motion.value) * depth
                    scaleY = scaleX
                    translationY = (1f - motion.value) * 22.dp.toPx()
                }.blur(blur), color = Color(0xAAF1F7FF), shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.2.dp, Brush.linearGradient(listOf(Color.White, Color(0x80CAF0FF), Color.White)))) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Accent)
                        IconButton(dismiss) { Icon(Icons.Outlined.Close, dismissLabel) }
                    }
                    HorizontalDivider(color = Color.White.copy(alpha=.76f))
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) { content(displayed) }
                }
            }
        }
    }
}

@Composable private fun DeskHeading(text: String) {
    Text(text, fontSize = 26.sp, lineHeight = 35.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = Ink)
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
                            Column(Modifier.weight(1f).background(Color.White.copy(alpha=.49f), RoundedCornerShape(12.dp)).padding(14.dp),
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

@Composable private fun SourceDetail(raw: String?, close: () -> Unit) {
    val uri = LocalUriHandler.current
    var error by remember(raw) { mutableStateOf(false) }
    ReadingWindow(raw, "引用来源", "关闭来源", false, close) { value ->
        val item = remember(value) { JSONObject(value) }
        DeskHeading(item.getString("title"))
        Text(evidenceLabel(item), color = Accent, fontWeight = FontWeight.Bold)
        Text(item.getString("quote"), fontFamily = FontFamily.Serif, fontSize = 18.sp, lineHeight = 28.sp, color = Ink)
        Text(item.getString("url"), color = Muted, style = MaterialTheme.typography.bodySmall)
        if (error) Text("设备无法打开此地址", color = Muted)
        Row {
            TextButton(close) { Text("关闭") }
            TextButton({ runCatching { uri.openUri(item.getString("url")) }.onFailure { error = true } },
                enabled = item.getString("url").startsWith("https://")) { Text("打开原文") }
        }
    }
}
