package cn.xux.cloudworkbench

import androidx.compose.foundation.layout.*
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

internal data class EventReport(val article: NewsArticle, val via: List<String>, val publisherHost: String?)
internal data class EventPage(val query: String, val complete: Boolean, val progress: String, val coverage: String,
    val publisherCount: Int, val reportCount: Int, val document: SearchDocument)

private fun parseEventPage(json: JSONObject): EventPage {
    require(json.getInt("version") == 2)
    fun JSONObject.optional(key: String) = optString(key).takeUnless { isNull(key) || it.isBlank() }
    val articles = json.getJSONArray("articles").objects().associate { row ->
        val via = row.getJSONArray("via")
        row.getString("id") to EventReport(NewsArticle(row.getString("title"), row.getString("publisher"), row.optional("time"),
            row.optional("timeKind"), row.optional("summary"), row.optional("link"), row.optional("language"),
            row.optional("readerId")), (0 until via.length()).map(via::getString), row.optional("publisherHost"))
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
        json.getInt("publisherCount"), articles.size, parseSearchDocument(json.getJSONObject("canvas"), articles))
}

internal class EventSearch(private val connection: () -> WorkbenchConnection?) {
    var page by mutableStateOf<EventPage?>(null)
        private set
    private var completedAttempt: Int? = null
    suspend fun read(q: String, attempt: Int, parent: String?, previousQuery: String) {
        if (completedAttempt == attempt && page?.let { it.complete && it.query == q } == true) return
        val transport = connection() ?: return
        var revision = -1
        suspend fun stream(search: String, context: String?) = transport.searchPages(search, context).collect { json ->
            val next = json.getInt("revision")
            require(next > revision)
            revision = next
            val value = parseEventPage(json)
            require(value.query == search)
            if (transport === connection()) {
                page = value.copy(query = q)
                if (value.complete) completedAttempt = attempt
            }
        }
        try { stream(q, parent) } catch (e: GatewayException) {
            if (e.status != 410 || parent == null) throw e
            stream((previousQuery.take(100) + " · " + q).take(240), null)
        }
    }
}

@Composable
internal fun EventSearchPage(vm: WorkbenchModel) {
    var draft by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var attempt by rememberSaveable { mutableIntStateOf(0) }
    var parent by rememberSaveable { mutableStateOf<String?>(null) }
    var previousQuery by rememberSaveable { mutableStateOf("") }
    var reader by remember { mutableStateOf<NewsArticle?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val connected = vm.serverDataConnected
    val focus = LocalFocusManager.current
    val page = vm.eventSearch.page?.takeIf { it.query.equals(submitted, ignoreCase = true) }
    fun submit(context: String? = null) {
        if (draft.isBlank() || !connected) return
        focus.clearFocus()
        parent = context
        previousQuery = submitted
        submitted = draft.trim()
        attempt++
        error = null
    }
    LaunchedEffect(submitted, attempt, connected) {
        if (submitted.isEmpty() || !connected) return@LaunchedEffect
        error = null
        try {
            vm.eventSearch.read(submitted, attempt, parent, previousQuery)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = when ((e as? GatewayException)?.status) {
                400 -> "请描述想了解的主题或问题"
                429 -> "服务器正在处理其他搜索，请稍后重试"
                401, 403 -> "请重新连接已配对的服务器"
                else -> "未能取得搜索页面，请重试"
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = LocalPagePadding.current)) {
        Text("智能搜索平台", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.headlineSmall)
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(draft, { draft = it.take(240) }, Modifier.weight(1f), singleLine = true,
                label = { Text("想了解什么") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }))
            Button(onClick = { submit() }, enabled = draft.isNotBlank() && connected) { Text("生成页面") }
        }
        if (!connected) Text("连接云端后可搜索", color = Muted)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (submitted.isEmpty()) {
            Text("输入主题或完整问题，例如“两种电池有什么区别”“京都三日游”或“西班牙大选”。搜索词会发送给已启用的检索与规划服务。",
                style = MaterialTheme.typography.bodyMedium, color = Muted)
        } else if (connected && error == null && page?.complete != true) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(page?.progress ?: "正在检索媒体和搜索引擎…", color = Muted)
        }
        if (page != null) key(submitted) {
            SearchCanvas(page, page.document, openReader = { reader = it }, openOriginal = vm::openSearchOriginal) { followUp ->
                draft = followUp
                submit(page.document.pageId)
            }
        }
    }
    reader?.let { NewsArticleReader(it, vm.newsFeed, connected, initialOriginal = true,
        openOriginal = vm::openSearchOriginal) { reader = null } }
}
