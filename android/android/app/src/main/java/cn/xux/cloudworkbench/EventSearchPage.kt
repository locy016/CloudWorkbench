package cn.xux.cloudworkbench

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

internal data class EventReport(val article: NewsArticle, val via: List<String>)
internal data class ReportGroup(val title: String, val reports: List<EventReport>)
internal data class EventExcerpt(val text: String, val report: EventReport)
internal data class EventView(val id: String, val title: String, val groups: List<ReportGroup>, val evidence: List<EventExcerpt>)
internal data class EventPage(val query: String, val complete: Boolean, val progress: String, val coverage: String,
    val publisherCount: Int, val reportCount: Int, val views: List<EventView>)

private fun parseEventPage(json: JSONObject): EventPage {
    require(json.getInt("version") == 1)
    fun JSONObject.optional(key: String) = optString(key).takeUnless { isNull(key) || it.isBlank() }
    val articles = json.getJSONArray("articles").objects().associate { row ->
        val via = row.getJSONArray("via")
        row.getString("id") to EventReport(NewsArticle(row.getString("title"), row.getString("publisher"), row.optional("time"),
            row.optional("timeKind"), row.optional("summary"), row.optional("link"), row.optional("language"),
            row.optional("readerId")), (0 until via.length()).map(via::getString))
    }
    val views = json.getJSONArray("views").objects().filter { it.optString("id") in setOf("timeline", "sources", "brief") }.map { view ->
        EventView(view.getString("id"), view.getString("title"), view.optJSONArray("groups")?.objects().orEmpty().map { group ->
            val ids = group.getJSONArray("items")
            ReportGroup(group.getString("title"), (0 until ids.length()).map { articles.getValue(ids.getString(it)) })
        }, view.optJSONArray("evidence")?.objects().orEmpty().map { item ->
            val report = articles.getValue(item.getString("ref"))
            val excerpt = when (item.getString("field")) {
                "summary" -> requireNotNull(report.article.summary)
                "title" -> report.article.title
                else -> error("未知的引用字段")
            }
            EventExcerpt(excerpt, report)
        })
    }
    val engines = json.getJSONArray("engines").objects().joinToString(" · ") {
        val state = when (it.getString("state")) {
            "ok" -> "${it.getInt("count")} 条"
            "disabled" -> "未配置"
            "failed" -> "暂不可用"
            else -> "检索中"
        }
        "${it.getString("name")} $state"
    }
    val status = "${json.getInt("done")}/${json.getInt("total")} 个入口已返回"
    val coverage = "$engines\n${json.getInt("unavailable")} 个入口未响应 · ${json.getInt("cachedFeeds")} 个订阅使用上次缓存"
    return EventPage(json.getString("query"), json.getBoolean("complete"), status, coverage,
        json.getInt("publisherCount"), articles.size, views)
}

internal class EventSearch(private val connection: () -> WorkbenchConnection?) {
    var page by mutableStateOf<EventPage?>(null)
        private set
    suspend fun read(q: String) {
        val transport = connection() ?: return
        var revision = -1
        transport.searchPages(q).collect { json ->
            val next = json.getInt("revision")
            require(next > revision)
            revision = next
            val value = parseEventPage(json)
            require(value.query == q)
            if (transport === connection()) page = value
        }
    }
}

@Composable
internal fun EventSearchPage(vm: WorkbenchModel) {
    var draft by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var attempt by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableStateOf("timeline") }
    var coverageOpen by rememberSaveable { mutableStateOf(false) }
    var reader by remember { mutableStateOf<NewsArticle?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val connected = vm.serverDataConnected
    val focus = LocalFocusManager.current
    val page = vm.eventSearch.page?.takeIf { it.query.equals(submitted, ignoreCase = true) }
    val list = rememberLazyListState()
    fun submit() {
        if (draft.isBlank() || !connected) return
        focus.clearFocus()
        submitted = draft.trim()
        attempt++
        selected = "timeline"
        error = null
    }
    LaunchedEffect(submitted, attempt, connected) {
        if (submitted.isEmpty() || !connected) return@LaunchedEffect
        error = null
        try {
            vm.eventSearch.read(submitted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = when ((e as? GatewayException)?.status) {
                400 -> "请补充更明确的事件关键词"
                429 -> "服务器正在处理其他搜索，请稍后重试"
                401, 403 -> "请重新连接已配对的服务器"
                else -> "未能取得搜索页面，请重试"
            }
        }
    }
    LaunchedEffect(attempt, selected) { list.scrollToItem(0) }
    Column(Modifier.fillMaxSize().padding(horizontal = LocalPagePadding.current)) {
        Text("搜索", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.headlineSmall)
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(draft, { draft = it.take(100) }, Modifier.weight(1f), singleLine = true,
                label = { Text("事件关键词") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }))
            Button(onClick = { submit() }, enabled = draft.isNotBlank() && connected) { Text("搜索事件") }
        }
        if (!connected) Text("连接云端后可搜索事件", color = Muted)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (submitted.isEmpty()) {
            Text("输入地点、人物或事件，查看不同媒体在何时报道了什么。搜索词会发送给已启用的搜索引擎。",
                style = MaterialTheme.typography.bodyMedium, color = Muted)
        } else if (connected && error == null && page?.complete != true) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(page?.progress ?: "正在检索媒体和搜索引擎…", color = Muted)
        }
        if (page != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("「${page.query}」 · ${page.publisherCount} 家来源 · ${page.reportCount} 篇报道",
                    Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { coverageOpen = !coverageOpen }) { Text("检索范围") }
            }
            if (coverageOpen) Text(page.coverage, style = MaterialTheme.typography.bodySmall, color = Muted)
            if (page.complete && page.reportCount == 0) Text("当前可用来源没有匹配报道。可尝试事件名称、地点或原文关键词。")
            if (page.complete && page.publisherCount == 1) Text("目前仅找到一家发布者，尚缺其他来源对照。", color = Muted)
            val view = page.views.find { it.id == selected } ?: page.views.firstOrNull()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                page.views.forEach { v ->
                    FilterChip(selected = v.id == view?.id, onClick = { selected = v.id }, label = { Text(v.title) })
                }
            }
            if (view != null) key(submitted, view.id) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val columns = if (maxWidth >= 660.dp) 2 else 1
                    LazyColumn(state = list, contentPadding = PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (view.id == "brief") {
                            items(view.evidence) { excerpt ->
                                Panel(Modifier.fillMaxWidth()) {
                                    Text(excerpt.text, style = MaterialTheme.typography.bodyLarge)
                                    TextButton(onClick = { reader = excerpt.report.article }) {
                                        Text("查看出处 · ${excerpt.report.article.publisher}")
                                    }
                                }
                            }
                        } else if (view.id == "sources") {
                            items(view.groups.chunked(columns), key = { it.first().title }) { pair ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    pair.forEach { group ->
                                        key(group.title) {
                                            SourceCard(group, Modifier.weight(1f)) { reader = it }
                                        }
                                    }
                                    if (pair.size < columns) Spacer(Modifier.weight(1f))
                                }
                            }
                        } else {
                            view.groups.forEach { group ->
                                item { Text(group.title, style = MaterialTheme.typography.titleMedium, color = Accent) }
                                items(group.reports, key = { it.article.link ?: it.article.title }) { report ->
                                    Panel(Modifier.fillMaxWidth()) { ReportContent(report, true) { reader = it } }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    reader?.let { NewsArticleReader(it, vm.newsFeed, connected, initialOriginal = true) { reader = null } }
}

@Composable
private fun SourceCard(group: ReportGroup, modifier: Modifier, open: (NewsArticle) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Panel(modifier) {
        Text(group.title, style = MaterialTheme.typography.titleMedium, color = Accent)
        (if (expanded) group.reports else group.reports.take(1)).forEach { report ->
            ReportContent(report, showPublisher = false, open)
        }
        if (group.reports.size > 1) TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "收起" else "查看该来源全部 ${group.reports.size} 篇")
        }
    }
}

@Composable
private fun ReportContent(report: EventReport, showPublisher: Boolean, open: (NewsArticle) -> Unit) {
    val a = report.article
    val kind = when (a.timeKind) { "published" -> "发布"; "updated" -> "更新"; else -> "页面日期" }
    val time = a.time?.take(16)?.replace('T', ' ')?.let { "$kind $it UTC" }
    Text(listOfNotNull(a.publisher.takeIf { showPublisher }, time).joinToString(" · "),
        style = MaterialTheme.typography.labelMedium, color = Muted)
    Text(a.title, style = MaterialTheme.typography.titleMedium)
    a.summary?.takeUnless { it == a.title }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(report.via.joinToString(" · "), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Muted)
        if (a.readerId != null) TextButton(onClick = { open(a) }) { Text("查看原文") }
        else a.link?.let { OpenNewsOriginalLink(it, label = "打开原网页") }
    }
}
