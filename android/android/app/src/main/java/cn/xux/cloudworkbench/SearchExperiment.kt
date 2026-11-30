package cn.xux.cloudworkbench

import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceError
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable internal fun SearchExperiment(vm: WorkbenchModel) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable { mutableStateOf("") }
    var question by rememberSaveable { mutableStateOf("") }
    var encoded by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf("") }
    var follow by rememberSaveable { mutableStateOf("") }
    val replies = vm.searchReplies
    var filter by rememberSaveable { mutableStateOf("") }
    var filtering by rememberSaveable { mutableStateOf(false) }
    var original by rememberSaveable { mutableStateOf("") }
    var originalQuote by rememberSaveable { mutableStateOf("") }
    val openSource: (JSONObject) -> Unit = { source ->
        originalQuote = source.getString("quote")
        original = source.getString("url")
    }
    var progress by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var busy by remember { mutableStateOf(false) }
    val result = remember(encoded) { encoded.takeIf(String::isNotEmpty)?.let(::JSONObject) }
    val page = remember(encoded, filter) { result?.let { readSearchView(it, filter) } }
    val choices = remember { mutableStateMapOf<String, String>() }
    var pending by remember { mutableStateOf("") }
    var reading by remember { mutableStateOf(false) }
    fun search(input: String, node: String? = null, prompt: String = follow) {
        if (input.isBlank() || busy) return
        focus.clearFocus()
        val submitted = input.trim().take(700)
        val followQuestion = prompt.trim()
        message = ""
        if (node == null) {
            replies.clear(); choices.clear(); reading = false; pending = ""; question = submitted; encoded = ""
            selected = ""; filter = ""; filtering = false
        }
        progress = "正在连接检索服务"; busy = true
        job = scope.launch {
            try {
                vm.search(submitted).collect { event ->
                    when (event.getString("type")) {
                        "progress" -> {
                            val count = event.optInt("count")
                            val hosts = event.optInt("hosts")
                            val queries = event.optInt("queries")
                            progress = if (hosts > 0 && queries > 0) "已检索 $queries 组关键词 · $hosts 个网站 · $count 段摘录"
                                else event.getString("text")
                        }
                        "result" -> if (node == null) {
                            if (reading && encoded.isNotBlank()) pending = event.toString() else encoded = event.toString()
                        } else {
                            replies[node] = JSONObject().put("question", followQuestion).put("result", event)
                        }
                        "error" -> message = event.getString("text")
                    }
                }
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) { message = error.message ?: "搜索未完成" }
            finally { busy = false }
        }
    }
    var exportText by rememberSaveable { mutableStateOf("") }
    fun save(uri: Uri?, pdf: Boolean) {
        if (uri == null) return
        val content = exportText
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { out ->
                        if (pdf) writeSearchPdf(content, out) else out.write(content.toByteArray())
                    }
                }
            }.fold({ message = "已保存" }, { message = "保存失败 · ${it.message}" })
        }
    }
    val md = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { save(it, false) }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { save(it, true) }
    if (original.isNotEmpty()) OriginalSource(original, originalQuote) { original = "" }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Spacer(Modifier.height(12.dp))
        Text("智能搜索平台", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = draft, onValueChange = { draft = it.take(600) }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), placeholder = { Text("搜索一个问题") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (!busy) { search(draft) } }),
            trailingIcon = {
                TextButton(onClick = {
                    if (busy) job?.cancel() else { search(draft) }
                }, enabled = busy || draft.isNotBlank()) { Text(if (busy) "停止" else "搜索") }
            })
        if (busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(progress, maxLines = 2, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        if (message.isNotBlank()) Text(message, color = Muted)
        if (result != null) {
            if (pending.isNotBlank()) TextButton(onClick = {
                encoded = pending; pending = ""; selected = ""; reading = false; choices.clear()
            }) { Text("查看更新后的结果") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(result.optString("pageTitle").ifBlank { question }, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                TextButton(onClick = { filtering = !filtering; filter = "" }) { Text("筛选") }
                var menu by remember { mutableStateOf(false) }
                Box {
                    TextButton(onClick = { menu = true }, enabled = page != null) { Text("保存") }
                    DropdownMenu(menu, { menu = false }) {
                        listOf("Markdown", "PDF").forEach { format ->
                            DropdownMenuItem(text = { Text(format) }, onClick = {
                                menu = false
                                exportText = searchMarkdown(question, page ?: return@DropdownMenuItem, result, filter, replies, choices)
                                val name = question.replace(Regex("""[^\p{L}\p{N} -]"""), "").take(55).ifBlank { "搜索结果" }
                                if (format == "PDF") pdf.launch("$name.pdf") else md.launch("$name.md")
                            })
                        }
                    }
                }
            }
            result.optString("scope").takeIf(String::isNotBlank)?.let { Text(it, color = Accent) }
            if (draft.trim() != question) Text(question, style = MaterialTheme.typography.bodySmall)
            if (filtering) OutlinedTextField(filter, { filter = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), placeholder = { Text("筛选日期、事实或维度") })
            val missing = result.optJSONArray("missing")
            if (missing != null && missing.length() > 0) Text("待补齐出处 · " + (0 until missing.length()).joinToString("、") { missing.getString(it) }, style = MaterialTheme.typography.bodySmall, color = Muted)
            if (page == null) Text(if (filter.isNotEmpty()) "没有匹配的结果" else "网关尚未返回可展示的内容结构")
            else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                SearchLayout(page, choices, { id, selectedId -> reading = true; choices[id] = selectedId }) { node ->
                    val label = node.label
                    val cells = node.cells
                    val open = selected == node.id
                    fun ask(text: String) {
                        val contextCells = cells.take(3)
                        val charactersPerCell = 240 / contextCells.size
                        val contextFacts = contextCells.joinToString("；") { cell ->
                            val subject = cell.optString("subject").take(charactersPerCell / 2)
                            val fact = cell.getString("text").take(charactersPerCell - subject.length)
                            listOf(subject, fact).filter(String::isNotBlank).joinToString("：")
                        }
                        search("只回答追问「$text」。选中「$label」：$contextFacts。原问题「${question.take(140)}」", node.replyKey, text)
                    }
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        if (node.type == "step") Canvas(Modifier.width(20.dp).fillMaxHeight()) {
                            val x = 6.dp.toPx()
                            drawLine(Outline, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                            drawCircle(Accent, 4.dp.toPx(), Offset(x, 22.dp.toPx()))
                        }
                        Column(Modifier.weight(1f)) {
                            Column(Modifier.fillMaxWidth().clickable { reading = true; selected = if (open) "" else node.id; follow = "" }
                                .padding(vertical = 10.dp)) {
                                val subject = cells.singleOrNull()?.optString("subject").orEmpty()
                                val caption = if (node.type != "step" && subject.isNotBlank() && node.row!!.getJSONArray("cells").length() > 1)
                                    "$label · $subject" else label
                                Text(node.title.ifBlank { caption }, color = Accent, style = MaterialTheme.typography.labelLarge)
                                if (cells.size == 1 || node.type == "step") {
                                    Text(cells.first().getString("text"))
                                } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    cells.forEach { cell ->
                                        Column(Modifier.weight(1f)) {
                                            val subject = cell.optString("subject")
                                            if (subject.isNotBlank()) Text(subject, fontWeight = FontWeight.Bold)
                                            Text(cell.getString("text"))
                                        }
                                    }
                                }
                                val count = cells.flatMap { it.getJSONArray("sources").objects() }.distinctBy { it.getString("url") }.size
                                Text(if (node.type == "sources") { if (open) "收起追问 ▴" else "追问这一项 ▾" } else if (open) "收起出处 ▴" else "$count 篇出处 ▾",
                                    color = Accent, style = MaterialTheme.typography.labelMedium)
                            }
                            if (open || node.type == "sources") {
                                cells.forEach { cell ->
                                    if (cells.size > 1) {
                                        Text(cell.optString("subject"), fontWeight = FontWeight.Bold)
                                        if (node.type == "step") Text(cell.getString("text"))
                                    }
                                    cell.getJSONArray("sources").objects().forEach { source ->
                                        SourcePassage(source, openSource)
                                    }
                                }
                                if (open) {
                                    node.questions.forEach { suggested ->
                                        TextButton(onClick = { ask(suggested) }, enabled = !busy) { Text(suggested) }
                                    }
                                    OutlinedTextField(follow, { follow = it.take(200) }, singleLine = true,
                                        modifier = Modifier.fillMaxWidth(), placeholder = { Text("只追问这一项") },
                                        trailingIcon = { TextButton(enabled = !busy && follow.isNotBlank(), onClick = { ask(follow) }) { Text("追问") } })
                                }
                                replies[node.replyKey]?.let { reply ->
                                    Text(reply.getString("question"), fontWeight = FontWeight.Bold)
                                    val detail = reply.getJSONObject("result")
                                    readSearchView(detail, "")?.let { subpage ->
                                        val prefix = node.replyKey + "/reply/"
                                        val detailChoices = choices.filterKeys { it.startsWith(prefix) }.mapKeys { it.key.removePrefix(prefix) }
                                        SearchLayout(subpage, detailChoices, { key, value -> choices[prefix + key] = value }) { part ->
                                            Text(part.caption, color = Accent)
                                            part.cells.forEach { cell ->
                                                if (cell.optString("subject").isNotBlank()) Text(cell.getString("subject"), fontWeight = FontWeight.Bold)
                                                Text(cell.getString("text"))
                                                cell.getJSONArray("sources").objects().forEach { SourcePassage(it, openSource) }
                                            }
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(color = Outline)
                        }
                    }
                }
            }
        }
    }
}


@Composable private fun SourcePassage(source: JSONObject, open: (JSONObject) -> Unit) {
    Text("检索摘录", style = MaterialTheme.typography.labelSmall, color = Muted)
    Text(source.getString("quote"), style = MaterialTheme.typography.bodyMedium)
    TextButton(onClick = { open(source) }) {
        Text("${source.getString("host")} · ${source.getString("title")} ↗")
    }
}

@Composable private fun OriginalSource(url: String, quote: String, close: () -> Unit) {
    var status by remember(url) { mutableStateOf("正在打开原文") }
    val needle = quote.trim().trimStart('*', '#', ' ', '·')
    val parts = needle.split("...", "…").map { it.trim().trimStart('*', ' ') }
        .filter { it.length >= 12 && it != needle }.sortedByDescending { it.length }
    val candidates = (listOf(needle) + parts).filter(String::isNotBlank).distinct()
    var fragment by remember(url) { mutableIntStateOf(0) }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = close) { Text("返回搜索结果") }
                    Text(android.net.Uri.parse(url).host.orEmpty(), color = Muted)
                }
                Text(status, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall, color = Muted)
                AndroidView(factory = { context ->
                    WebView(context).apply {
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        setFindListener { _, count, finished ->
                            if (finished) {
                                if (count > 0) status = if (fragment == 0) "已在网页中定位摘录" else "已在网页中定位部分摘录"
                                else if (fragment + 1 < candidates.size) findAllAsync(candidates[++fragment])
                                else status = "当前网页未匹配到这段摘录"
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            private var failed = false
                            override fun onPageStarted(view: WebView, pageUrl: String, favicon: android.graphics.Bitmap?) {
                                failed = false
                                status = "正在打开原文"
                            }
                            override fun onPageFinished(view: WebView, pageUrl: String) {
                                if (!failed && candidates.isNotEmpty()) {
                                    fragment = 0
                                    status = "正在网页中查找摘录"
                                    view.findAllAsync(candidates.first())
                                }
                            }
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                                request.url.scheme !in setOf("https", "http")
                            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                if (request.isForMainFrame) { failed = true; status = "原网站未能加载 · ${error.description}" }
                            }
                        }
                        loadUrl(url)
                    }
                }, modifier = Modifier.fillMaxSize(), onRelease = { it.stopLoading(); it.destroy() })
            }
        }
    }
}
