package cn.xux.cloudworkbench

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.UUID

internal val searchTerminalStates = setOf("done", "cancelled", "failed")

internal class ExperimentSearch(private val prefs: SharedPreferences, private val connection: () -> WorkbenchConnection?) {
    var job by mutableStateOf(prefs.getString("experimentSearch", null)?.let { runCatching { JSONObject(it) }.getOrNull() })
        private set
    var cancelPending by mutableStateOf(prefs.getBoolean("experimentSearchCancel", false))
        private set
    var notice by mutableStateOf<String?>(null)
        private set

    var topicFeed by mutableStateOf<JSONObject?>(null)
        private set

    suspend fun watchTopics() {
        while (true) {
            val transport = connection() ?: return
            try {
                val feed = transport.sync("/v1/search/topics")
                if (transport !== connection()) return
                topicFeed = feed
                delay(when (feed.optString("state")) {
                    "refreshing" -> 3000L
                    "unavailable" -> 60000L
                    else -> 300000L
                })
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (transport !== connection()) return
                topicFeed = JSONObject(topicFeed?.toString() ?: "{}").put("state", "unavailable")
                delay(30000)
            }
        }
    }

    private fun save(value: JSONObject) {
        job = value
        prefs.edit().putString("experimentSearch", value.toString()).putBoolean("experimentSearchCancel", cancelPending).apply()
    }

    fun start(question: String, follow: Boolean) {
        if (question.isBlank() || job?.optString("state")?.let { it !in searchTerminalStates } == true) return
        val parent = job?.optString("id")?.takeIf { follow && job?.optString("state") == "done" }
        cancelPending = false
        notice = null
        save(JSONObject().put("id", UUID.randomUUID().toString()).put("question", question.trim())
            .put("parent", parent).put("state", "submitting"))
    }

    fun cancel() {
        val value = job ?: return
        if (value.optString("state") in searchTerminalStates) return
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
            if (local.getString("id") != id || local.optString("state") in searchTerminalStates) return
            val transport = connection() ?: return
            try {
                val base = "/v1/search"
                val revision = local.optJSONObject("progress")?.optLong("revision", -1L) ?: -1L
                val value = when {
                    local.optString("state") == "submitting" -> transport.request(base, JSONObject().put("id", id)
                        .put("question", local.getString("question")).put("parent", local.opt("parent")))
                    cancelPending -> transport.request("$base/$id/cancel", JSONObject())
                    revision >= 0 -> transport.sync("$base/$id/updates/$revision")
                    else -> transport.sync("$base/$id")
                }
                if (job?.optString("id") != id || transport !== connection()) return
                check(value.getString("id") == id)
                notice = null
                if (value.getString("state") in searchTerminalStates) cancelPending = false
                if (value.toString() != local.toString()) save(value)
                if (value.getString("state") in searchTerminalStates) return
                retry = 1000L
                if (!cancelPending && value.optJSONObject("progress")?.has("revision") != true) delay(800)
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
