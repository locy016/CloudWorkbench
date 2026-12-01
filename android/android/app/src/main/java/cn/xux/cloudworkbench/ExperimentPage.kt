package cn.xux.cloudworkbench

import androidx.core.net.toUri
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

@Composable internal fun ExperimentPage(search: ExperimentSearch, newsFeed: NewsFeed, online: Boolean, openMenu: () -> Unit) {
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
    var topicDetail by rememberSaveable { mutableStateOf<String?>(null) }
    var reportOpen by rememberSaveable { mutableStateOf(active) }
    var source by rememberSaveable { mutableStateOf<String?>(null) }
    var sourceJobId by rememberSaveable { mutableStateOf<String?>(null) }
    val query = if (active) job.optString("question") else draft ?: "AI时事"
    val lastQuestion = job?.optString("question").orEmpty()
    val openExisting = !active && result != null && (query.isBlank() || query.trim() == lastQuestion.trim())
    val revisit = !active && state in setOf("failed", "cancelled") && query.isBlank()
    val primaryLabel = when {
        active -> "查看进度"
        revisit -> "查看任务"
        openExisting -> "打开结果"
        else -> "搜索"
    }
    val focus = LocalFocusManager.current
    val backdrop = rememberSearchBackdrop()
    val reportBackdrop = rememberSearchBackdrop()
    val referenceBackdrop = rememberSearchBackdrop()
    LaunchedEffect(online) { if (online) search.watchTopics() }
    fun submit(follow: Boolean, question: String = query) {
        focus.clearFocus()
        topicDetail = null
        search.start(question, follow)
        draft = ""
        reportOpen = true
    }
    val covered = reportOpen || topicDetail != null || source != null
    val stageBlur by animateDpAsState(if (covered) (if (reportOpen) 3.dp else 10.dp) else 0.dp, tween(230), label = "阅读景深")
    val arrival = remember { Animatable(0f) }
    LaunchedEffect(Unit) { arrival.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }
    var editing by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize().blur(stageBlur).captureForReport(reportBackdrop, covered)) {
        SearchSky(backdrop, Modifier.matchParentSize())
        val inset = if (maxWidth < 420.dp) 12.dp else 24.dp
        val compact = maxHeight < 430.dp
        val showSearchIcon = maxWidth > 420.dp
        ExperimentMenuButton(openMenu, Modifier.align(Alignment.TopStart))
        Column(Modifier.align(Alignment.Center).widthIn(max = 860.dp).fillMaxWidth().padding(horizontal = inset),
            horizontalAlignment = Alignment.CenterHorizontally) {
            FrostedPane(backdrop, Modifier.fillMaxWidth().graphicsLayer {
                alpha = arrival.value
                translationY = (1f - arrival.value) * 14.dp.toPx()
            }, focused = editing) {
                Row(Modifier.fillMaxWidth().padding(7.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextField(value = query, onValueChange = { draft = it.take(1500) }, readOnly = active,
                        modifier = Modifier.weight(1f).testTag("searchQuery").onFocusChanged { editing = it.isFocused },
                        leadingIcon = if (showSearchIcon) ({ Icon(Icons.Outlined.Search, null, tint = Color(0xFFD5F2FF)) }) else null,
                        placeholder = { Text("输入搜索问题", maxLines = 1, color = Color(0xFFDAE9FA)) }, maxLines = if (compact) 1 else 2,
                        trailingIcon = if (!active && (query.isNotEmpty() || result != null && !openExisting)) ({
                            Row {
                                if (query.isNotEmpty()) IconButton({ draft = "" }) {
                                    Icon(Icons.Outlined.Close, "清空输入", Modifier.size(18.dp))
                                }
                                if (result != null && !openExisting) IconButton({ focus.clearFocus(); reportOpen = true }) {
                                    Icon(Icons.Outlined.History, "最近结果", Modifier.size(20.dp))
                                }
                            }
                        }) else null,
                        colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent, focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                            focusedTrailingIconColor = Color.White, unfocusedTrailingIconColor = Color(0xFFDBEBFF), focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent, cursorColor = Color.White))
                    if (state == "done" && !openExisting && !draft.isNullOrBlank()) TextButton({ submit(true) }, enabled = online, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text("追问") }
                    Button(onClick = {
                        if (active || revisit || openExisting) {
                            focus.clearFocus()
                            reportOpen = true
                        } else submit(false)
                    },
                        enabled = active || revisit || openExisting || (online && query.isNotBlank()),
                        colors = ButtonDefaults.buttonColors(disabledContainerColor = Color(0x554B82BD),
                            disabledContentColor = Color(0xFFB9D2EA)),
                        shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
                        AnimatedContent(primaryLabel, transitionSpec = {
                            (fadeIn(tween(160)) + slideInVertically { it/3 }) togetherWith fadeOut(tween(100))
                        }, label = "搜索操作") { label -> Text(label, maxLines = 1) }
                    }
                }
            }
            if ((!online && !active) || (!active && job != null && !job.isNull("parent")))
                Row(Modifier.padding(top = 7.dp).background(Color.White.copy(alpha = .68f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!online && !active) Text("连接服务器后可搜索", color = Ink, style = MaterialTheme.typography.labelMedium)
                if (!active && job != null && !job.isNull("parent")) TextButton({
                    search.previous(); reportOpen = true
                }, enabled = online) { Text("返回原问题") }
            }
        }
        if (!compact || maxHeight >= 360.dp) {
            TopicShelf(backdrop, topics, feed?.optString("state"), generated, online, compact = maxHeight < 530.dp,
                modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 1000.dp).fillMaxWidth()
                    .padding(start = inset, end = inset, bottom = if (compact) 4.dp else 16.dp)) {
                focus.clearFocus()
                topicDetail = it.toString()
            }
        }
    }
    ReadingWindow(job.takeIf { reportOpen }, "搜索结果", "关闭结果", source != null, { reportOpen = false },
        reportBackdrop, scrollKey = id, capture = referenceBackdrop.takeIf { source != null }) { snapshot ->
        val question = snapshot.optString("question")
        val report = snapshot.optJSONObject("result")
        if (snapshot.optString("state") == "done" && report != null) {
            SearchReport(report, question) { sourceJobId = snapshot.getString("id"); source = it.toString() }
            TextButton({ submit(false, question) }, enabled = online && question.isNotBlank()) { Text("重新检索此问题") }
        } else {
            SearchProcess(snapshot, online, search.cancelPending, search.notice, search::cancel)
        }
    }
    ReadingWindow(topicDetail, "热点选题", "关闭话题", source != null, { topicDetail = null },
        frost = reportBackdrop, capture = referenceBackdrop.takeIf { source != null }) { raw ->
        val item = remember(raw) { JSONObject(raw) }
        Text(item.getString("category") + "   ·   " + item.getString("date"), color = Accent)
        DeskHeading(item.getString("headline"))
        Text(item.getString("question"), color = Ink)
        Button({ submit(false, item.getString("question")) }, enabled = online && !active) { Text("搜索") }
        HorizontalDivider(color = Outline)
        Text("延伸提问", fontWeight = FontWeight.Bold, color = Muted)
        TextButton({ submit(false, item.getString("hint")) }, enabled = online && !active) { Text(item.getString("hint")) }
        TextButton({ sourceJobId = null; source = raw }) { Text("查看来源  ·  " + item.getString("url").toUri().host.orEmpty()) }
    }
    SourceDetail(source, sourceJobId, newsFeed, online, referenceBackdrop) { source = null }
}

@Composable private fun <T : Any> ReadingWindow(item: T?, label: String, dismissLabel: String, covered: Boolean,
    dismiss: () -> Unit, frost: SearchBackdrop? = null, scrollKey: String? = null,
    capture: SearchBackdrop? = null, content: @Composable ColumnScope.(T) -> Unit) {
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
        val frame = if (capture == null) Modifier else Modifier.captureForReport(capture, true)
        BoxWithConstraints(Modifier.fillMaxSize().then(frame), contentAlignment = Alignment.Center) {
            if (capture != null && frost != null) SampledScene(frost, Modifier.matchParentSize())
            Box(Modifier.matchParentSize().graphicsLayer { alpha = motion.value }
                .background(Color(0x24203E70)).pointerInput(dismiss) { detectTapGestures { dismiss() } })
            Surface(Modifier.padding(16.dp).widthIn(max = 810.dp).fillMaxWidth().heightIn(max = maxHeight * .86f)
                .graphicsLayer {
                    alpha = motion.value
                    scaleX = (.96f + .04f * motion.value) * depth
                    scaleY = scaleX
                    translationY = (1f - motion.value) * 22.dp.toPx()
                }.blur(blur), color = if (frost == null) Color(0xAAF1F7FF) else Color.Transparent, shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.2.dp, Brush.linearGradient(listOf(Color.White, Color(0x80CAF0FF), Color.White)))) {
                Box {
                    if (frost != null) ReportGlass(frost, Modifier.matchParentSize())
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Accent)
                            IconButton(dismiss) { Icon(Icons.Outlined.Close, dismissLabel) }
                        }
                        HorizontalDivider(color = Color.White.copy(alpha=.76f))
                        val scroll = key(scrollKey) { rememberScrollState() }
                        Column(Modifier.verticalScroll(scroll).padding(vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) { content(displayed) }
                    }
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
        Spacer(Modifier.width(8.dp)); Text(if (matched == sources.size) "${sources.size} 段网页摘录" else "${sources.size} 段引用 · ${sources.size - matched} 段待核对", color = Accent, style = MaterialTheme.typography.labelLarge)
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
                                        modifier = Modifier.testTag("source-reference"), contentPadding = PaddingValues(horizontal = 2.dp)) {
                                        Column(Modifier.fillMaxWidth()) {
                                            val source = sources[index]
                                            Text("［${index + 1}］" + source.getString("title"), color = Accent,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            val excerpt = source.optJSONObject("passage")?.optString("hit") ?: source.getString("quote")
                                            val prefix = if (source.optString("status") == "matched") "原文" else "待核对摘录"
                                            Text("$prefix  “$excerpt”", color = Ink, maxLines = 2,
                                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                        }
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

@Composable private fun SourceDetail(raw: String?, jobId: String?, feed: NewsFeed, online: Boolean, backdrop: SearchBackdrop, close: () -> Unit) {
    var readerOpen by rememberSaveable(raw) { mutableStateOf(false) }
    val readerBackdrop = rememberSearchBackdrop()
    ReadingWindow(raw, "引用来源", "关闭来源", readerOpen, close, frost = backdrop, capture = readerBackdrop.takeIf { readerOpen }) { value ->
        val item = remember(value) { JSONObject(value) }
        DeskHeading(item.getString("title"))
        val status = item.optString("status")
        val matched = status == "matched"
        val fromFeed = status == "feed"
        val passage = item.optJSONObject("passage")
        Text(when (status) {
            "matched" -> "网页原文"
            "feed" -> "订阅摘要"
            else -> "待核对的摘录"
        }, color = Accent, fontWeight = FontWeight.Bold)
        if (!matched && !fromFeed) {
            val fallback = if (status == "unmatched")
                "当时的核验未能在正文中定位这段摘录。" else "当时未取得可核验的网页正文，未记录具体原因。"
            Text(item.optString("reason", fallback), color = Muted)
        }
        Text(buildAnnotatedString {
            if (matched) append(passage?.optString("before").orEmpty())
            withStyle(if (matched) SpanStyle(background = Color(0x6652C6FF), fontWeight = FontWeight.SemiBold) else SpanStyle()) {
                val quote = item.getString("quote")
                append(when {
                    matched -> passage?.optString("hit") ?: quote
                    fromFeed -> quote.ifBlank { "来源未提供摘要。" }
                    else -> quote
                })
            }
            if (matched) append(passage?.optString("after").orEmpty())
        }, fontFamily = FontFamily.Serif, fontSize = 18.sp, lineHeight = 28.sp, color = Ink)
        Text(item.getString("url"), color = Muted, style = MaterialTheme.typography.bodySmall)
        Row {
            TextButton(close) { Text("关闭") }
            TextButton({ readerOpen = true },
                enabled = item.getString("url").startsWith("https://")) { Text("打开原文") }
        }
    }
    if (readerOpen && raw != null) {
        val article = remember(raw) {
            val item = JSONObject(raw)
            val address = item.getString("url")
            NewsArticle(item.getString("title"), address.toUri().host.orEmpty(), null, null, null,
                address, null, address)
        }
        NewsArticleReader(article, feed, online, initialOriginal = true,
            citation = SearchArticleRef(article.link!!, jobId), glass = readerBackdrop) { readerOpen = false }
    }

}
