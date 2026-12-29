package cn.xux.cloudworkbench

import android.content.SharedPreferences
import androidx.compose.runtime.*
import org.json.JSONObject
import java.util.UUID

internal data class TaskTarget(val id: String, val turn: String, val title: String) {
    fun matches(thread: JSONObject?) = thread?.optString("id") == id && thread.optString("turnId") == turn
}

internal fun WorkbenchModel.taskTarget(): TaskTarget? {
    val thread = activeThread ?: return null
    val turn = thread.optString("turnId").takeUnless { it.isBlank() || it == "null" } ?: return null
    return TaskTarget(thread.getString("id"), turn, threadTitle(thread))
}

internal data class Instruction(val target: TaskTarget, val text: String, val requestId: String = UUID.randomUUID().toString()) {
    fun json() = JSONObject().put("text", text).put("expectedTurnId", target.turn).put("requestId", requestId)
}

internal class TaskControls(private val prefs: SharedPreferences) {
    var followed by mutableStateOf(prefs.getStringSet("followed-tasks", null).orEmpty().toSet())
        private set
    fun follow(id: String) {
        followed = if (id in followed) followed - id else followed + id
        prefs.edit().putStringSet("followed-tasks", followed).apply()
    }
    val answers = mutableMapOf<String, MutableMap<String, String>>()
    var stopping by mutableStateOf<TaskTarget?>(null)
    var resuming by mutableStateOf<ResumeTarget?>(null)
    var editing by mutableStateOf<Instruction?>(null)
    var pending by mutableStateOf(prefs.getString("pending-instruction", null)?.let {
        runCatching {
            val record = JSONObject(it)
            Instruction(TaskTarget(record.getString("id"), record.getString("expectedTurnId"), record.getString("title")),
                record.getString("text"), record.getString("requestId"))
        }.getOrNull()
    })
    var notice by mutableStateOf<String?>(null)
    var accepted by mutableStateOf<String?>(null)
    fun open(target: TaskTarget) {
        notice = null
        accepted = null
        editing = pending ?: Instruction(target, "")
    }
    fun persist(instruction: Instruction) {
        val record = instruction.json().put("id", instruction.target.id).put("title", instruction.target.title)
        check(prefs.edit().putString("pending-instruction", record.toString()).commit()) { "保存回执编号失败，未发送" }
    }
    fun clearPending() {
        prefs.edit().remove("pending-instruction").apply()
        pending = null
    }
}
