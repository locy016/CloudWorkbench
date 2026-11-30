package cn.xux.cloudworkbench

import android.content.SharedPreferences
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.UUID

private val terminal = setOf("done", "cancelled", "failed")

internal class ExperimentSearch(private val prefs: SharedPreferences, private val connection: () -> WorkbenchConnection?) {
    var job by mutableStateOf(prefs.getString("experimentSearch", null)?.let { runCatching { JSONObject(it) }.getOrNull() })
        private set
    var cancelPending by mutableStateOf(prefs.getBoolean("experimentSearchCancel", false))
        private set
    var notice by mutableStateOf<String?>(null)
        private set

    private fun save(value: JSONObject) {
        job = value
        prefs.edit().putString("experimentSearch", value.toString()).putBoolean("experimentSearchCancel", cancelPending).apply()
    }

    fun start(question: String, follow: Boolean) {
        if (question.isBlank() || job?.optString("state")?.let { it !in terminal } == true) return
        val parent = job?.optString("id")?.takeIf { follow && job?.optString("state") == "done" }
        cancelPending = false
        notice = null
        save(JSONObject().put("id", UUID.randomUUID().toString()).put("question", question.trim())
            .put("parent", parent).put("state", "submitting"))
    }

    fun cancel() {
        val value = job ?: return
        if (value.optString("state") in terminal) return
        cancelPending = true
        save(value)
    }

    fun previous() {
        val parent = job?.takeUnless { it.isNull("parent") }?.getString("parent") ?: return
        notice = null
        cancelPending = false
        save(JSONObject().put("id", parent).put("state", "loading"))
    }

    suspend fun observe(id: String) {
        var retry = 1000L
        while (true) {
            val local = job ?: return
            if (local.getString("id") != id || local.optString("state") in terminal) return
            val transport = connection() ?: return
            try {
                val base = "/v1/search"
                val value = when {
                    local.optString("state") == "submitting" -> transport.request(base, JSONObject().put("id", id)
                        .put("question", local.getString("question")).put("parent", local.opt("parent")))
                    cancelPending -> transport.request("$base/$id/cancel", JSONObject())
                    else -> transport.sync("$base/$id")
                }
                if (job?.optString("id") != id || transport !== connection()) return
                check(value.getString("id") == id)
                notice = null
                if (value.getString("state") in terminal) cancelPending = false
                save(value)
                if (value.getString("state") in terminal) return
                retry = 1000L
                if (!cancelPending) delay(1200)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (job?.optString("id") != id || transport !== connection()) return
                if (e is GatewayException && e.status in setOf(400, 404, 409, 429)) {
                    cancelPending = false
                    save(JSONObject(local.toString()).put("state", "failed").put("error", e.message))
                    return
                }
                notice = "连接暂时不可用，将按原任务编号重试"
                delay(retry)
                retry = (retry * 2).coerceAtMost(10000)
            }
        }
    }
}

@Composable internal fun ExperimentPage(search: ExperimentSearch, online: Boolean) {
    val job = search.job
    val id = job?.optString("id")
    val state = job?.optString("state")
    val active = job != null && state !in terminal
    var query by rememberSaveable { mutableStateOf("") }
    var source by remember(id) { mutableStateOf<JSONObject?>(null) }
    val focus = LocalFocusManager.current
    val uri = LocalUriHandler.current
    LaunchedEffect(id, online, search.cancelPending) {
        if (online && id != null) search.observe(id)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(LocalPagePadding.current),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("智能搜索", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(query, { query = it.take(1500) }, Modifier.fillMaxWidth().testTag("searchQuery"),
            label = { Text(if (state == "done") "输入新问题，或继续追问" else "想查什么？") }, maxLines = 4)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fun submit(follow: Boolean) { focus.clearFocus(); search.start(query, follow); query = "" }
            Button({ submit(false) }, enabled = online && !active && query.isNotBlank()) { Text("搜索") }
            if (state == "done") OutlinedButton({ submit(true) }, enabled = online && query.isNotBlank()) { Text("追问") }
            if (active) OutlinedButton(search::cancel, enabled = !search.cancelPending) { Text("取消搜索") }
        }
        job?.optString("question")?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
        if (active) LinearProgressIndicator(Modifier.fillMaxWidth())
        val status = when {
            !online && active -> "连接恢复后将续接此任务"
            !online -> "连接服务器后可搜索"
            search.cancelPending -> "正在确认取消"
            search.notice != null -> search.notice
            else -> when (state) {
                "submitting", "starting" -> "正在启动检索"
                "loading" -> "正在读取原问题"
                "searching" -> "正在检索网页"
                "checking" -> "正在核验引用"
                "failed" -> job.optString("error", "检索失败")
                "cancelled" -> "搜索已取消"
                else -> null
            }
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        if (!active && job != null && !job.isNull("parent")) TextButton(search::previous, enabled = online) { Text("返回原问题") }
        job?.optJSONObject("result")?.let { result ->
            val sources = result.getJSONArray("sources").objects()
            Text(result.getString("title"), style = MaterialTheme.typography.titleLarge)
            val columns = result.getJSONArray("columns")
            val matrixScroll = rememberScrollState()
            result.getJSONArray("rows").objects().forEach { row ->
                Text(row.getString("label"), style = MaterialTheme.typography.titleSmall)
                Row(if (columns.length() > 0) Modifier.horizontalScroll(matrixScroll) else Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.getJSONArray("cells").objects().forEachIndexed { col, cell ->
                        OutlinedCard(if (columns.length() > 0) Modifier.width(220.dp) else Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                if (columns.length() > 0) Text(columns.getString(col), color = Accent)
                                Text(cell.getString("text"))
                                val refs = cell.getJSONArray("refs")
                                if (refs.length() == 0) Text("缺少来源", style = MaterialTheme.typography.labelSmall)
                                for (i in 0 until refs.length()) {
                                    val index = sources.indexOfFirst { it.getString("id") == refs.getString(i) }
                                    if (index >= 0) TextButton({ source = sources[index] }) {
                                        Text("［${index + 1}］" + evidenceLabel(sources[index]))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (sources.isNotEmpty()) Text("来源", style = MaterialTheme.typography.titleMedium)
            sources.forEachIndexed { index, item -> TextButton({ source = item }) { Text("［${index + 1}］" + item.getString("title")) } }
        }
    }
    source?.let { item ->
        var openError by remember(item) { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { source = null }, title = { Text(item.getString("title")) },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(evidenceLabel(item), color = Accent)
                Text(item.getString("quote"))
                Text(item.getString("url"), style = MaterialTheme.typography.bodySmall)
                if (openError) Text("设备无法打开此地址")
            } },
            confirmButton = { TextButton({ runCatching { uri.openUri(item.getString("url")) }.onFailure { openError = true } },
                enabled = item.getString("url").startsWith("https://")) { Text("打开原文") } },
            dismissButton = { TextButton({ source = null }) { Text("关闭") } })
    }
}

private fun evidenceLabel(source: JSONObject) = when (source.optString("status")) {
    "matched" -> "引文与原文匹配"
    "unmatched" -> "原文未匹配此引文"
    else -> "原网页暂无法核验"
}

