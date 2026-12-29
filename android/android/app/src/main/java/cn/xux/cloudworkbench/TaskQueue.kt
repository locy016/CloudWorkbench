package cn.xux.cloudworkbench

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

import org.json.JSONObject

internal data class QueuedTask(
    val requestId: String, val threadId: String, val project: String, val preview: String,
    val priority: Int, val images: Int, val created: Long
)
internal data class QueueSnapshot(val paused: Boolean, val reason: String, val items: List<QueuedTask>, val limit: Int)
internal data class ResumeTarget(val id: String, val updated: Long, val title: String)

internal fun parseQueue(json: JSONObject) = QueueSnapshot(
    json.getBoolean("paused"), json.optString("reason").takeUnless { it == "null" }.orEmpty(),
    json.getJSONArray("items").objects().map {
        QueuedTask(it.getString("requestId"), it.getString("threadId"), it.optString("projectId"),
            it.getString("preview"), it.getInt("priority"), it.optInt("images"), it.getLong("created"))
    }, json.getInt("limit")
)

@Composable
internal fun ResumeButton(vm: WorkbenchModel, target: ResumeTarget) {
    TextButton(onClick = { vm.taskControls.resuming = target }, modifier = Modifier.testTag("resume-${target.id}")) {
        Text("继续执行")
    }
}

@Composable
internal fun ResumeDialog(vm: WorkbenchModel) {
    val target = vm.taskControls.resuming ?: return
    val enabled = vm.canResume(target)
    fun close() { vm.taskControls.resuming = null }
    AlertDialog(onDismissRequest = ::close, title = { Text("继续执行中断的任务？") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(target.title, style = MaterialTheme.typography.titleMedium)
                Text(if (enabled) "将在原会话开启新一轮。Codex 会先检查进度，再继续剩余工作。已执行的操作可能已经生效。"
                    else "任务状态已变化或正在执行其他任务，请稍后查看。")
                if (vm.taskQueue?.paused == true) Text("其他排队任务仍保持暂停。", color = Muted)
            }
        },
        confirmButton = { Button(onClick = { close(); vm.resumeTask(target) }, enabled = enabled) { Text("确认继续") } },
        dismissButton = { TextButton(onClick = ::close) { Text("返回") } })
}

@Composable
internal fun QueueShortcuts(vm: WorkbenchModel) {
    val queue = vm.taskQueue ?: return
    val thread = vm.current
    val target = thread?.takeIf { it.optString("status") == "interrupted" }?.let {
        ResumeTarget(it.getString("id"), it.optLong("updated"), vm.threadTitle(it))
    }
    val showResume = target != null && vm.canResume(target)
    if (!queue.paused && queue.items.isEmpty() && !showResume) return
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(Modifier.widthIn(max = 824.dp).fillMaxWidth().padding(horizontal = LocalPagePadding.current),
            verticalAlignment = Alignment.CenterVertically) {
            val first = queue.items.indexOfFirst { it.threadId == vm.currentId }
            val summary = when {
                !vm.serverDataConnected -> "恢复连接后更新队列"
                queue.paused -> "队列已暂停 · ${queue.items.size} 项等待"
                first >= 0 -> "本会话排在第 ${first + 1} 位 · 共 ${queue.items.size} 项"
                queue.items.isNotEmpty() -> "排队中 · ${queue.items.size} 项"
                else -> "上次任务已中断"
            }
            Text(summary, Modifier.weight(1f), color = if (queue.paused) Amber else Muted,
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (showResume) ResumeButton(vm, checkNotNull(target))
            if (queue.paused || queue.items.isNotEmpty()) {
                TextButton(onClick = { vm.openProject("任务") }) { Text("管理队列") }
            }
        }
    }
}

@Composable
internal fun QueuePanel(vm: WorkbenchModel) {
    val queue = vm.taskQueue ?: return
    val enabled = vm.serverDataConnected && !vm.busy
    var removing by remember { mutableStateOf<QueuedTask?>(null) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    Panel(Modifier.fillMaxWidth().testTag("taskQueue")) {
        TaskPanelHeading("任务队列 · ${queue.items.size}", Icons.Outlined.PlaylistPlay) {
            TextButton(onClick = { vm.editQueue(if (queue.paused) "continue" else "pause") },
                enabled = enabled, modifier = Modifier.testTag("toggleQueue")) {
                Text(if (queue.paused) "继续队列" else "暂停队列")
            }
        }
        if (queue.paused) Text(queue.reason.ifBlank { "队列已暂停" }, color = Amber)
        Text(when {
            !vm.serverDataConnected -> "正在显示上次同步的队列，连接后可操作"
            queue.items.isEmpty() && queue.paused -> "先添加多项任务，调好顺序后点「继续队列」。"
            queue.items.isEmpty() -> "执行中可直接排队。想一次安排多项，可先暂停队列。"
            else -> "高优先级先执行，同档按加入顺序。调整顺序不会打断当前任务。"
        }, style = MaterialTheme.typography.bodySmall, color = Muted)
        val shown = if (expanded) queue.items else queue.items.take(4)
        shown.forEachIndexed { index, item ->
            key(item.requestId) {
                HorizontalDivider(color = Outline)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = AccentSurface, shape = MaterialTheme.shapes.small) {
                        Text((index + 1).toString(), Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = Accent)
                    }
                    Column(Modifier.weight(1f).clickable(enabled = enabled, onClickLabel = "打开会话") {
                        vm.select(item.threadId)
                    }.padding(horizontal = 10.dp, vertical = 4.dp)) {
                        Text(item.preview, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(vm.projectName(item.project) + " · " + whenText(item.created) +
                            if (item.images > 0) " · ${item.images} 张图片" else "", color = Muted,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { removing = item }, enabled = enabled,
                        modifier = Modifier.testTag("remove-${item.requestId}")) {
                        Icon(Icons.Outlined.Close, "移除第 ${index + 1} 项", tint = Muted)
                    }
                }
                Row(Modifier.padding(start = 36.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("高", "普通", "低").forEachIndexed { i, label ->
                        val level = 2 - i
                        FilterChip(selected = item.priority == level, enabled = enabled,
                            onClick = { if (item.priority != level) vm.editQueue("priority", item, level) },
                            label = { Text(label) }, modifier = Modifier.testTag("priority-${item.requestId}-$level"))
                    }
                }
            }
        }
        ActionRow {
            if (queue.items.size > 4) TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "收起" else "查看全部 ${queue.items.size} 项")
            }
            FilledTonalButton(onClick = { vm.openProject() }, enabled = !vm.busy) {
                Text(if (vm.enqueueDraft) "添加任务" else "前往对话")
            }
            TextButton(onClick = { vm.newThread(); vm.openProject() }, enabled = !vm.busy) { Text("新会话") }
        }
    }
    removing?.let { item ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("从队列移除？") },
            text = { Text("${item.preview}\n\n仅移除这条待执行任务，已有对话不受影响。") },
            confirmButton = { TextButton(onClick = { removing = null; vm.editQueue("remove", item) },
                enabled = enabled && item in queue.items) { Text("确认移除") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("保留") } })
    }
}
