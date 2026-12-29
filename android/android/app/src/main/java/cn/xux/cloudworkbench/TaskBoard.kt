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

private data class TaskRow(val item: Continuation, val tone: TaskTone)

private fun taskRows(vm: WorkbenchModel): List<TaskRow> {
    val tasks = linkedMapOf<String, TaskRow>()
    vm.continuations.forEach {
        tasks.putIfAbsent(it.id, TaskRow(it, if (it.state in setOf("执行中", "受理中")) TaskTone.Active else TaskTone.Waiting))
    }
    val results = vm.latestResults.associateBy { it.id }
    for (thread in vm.threads) {
        val id = thread.getString("id")
        if (id in tasks) continue
        val (state, tone) = when (thread.optString("status")) {
            "interrupted" -> "已中断" to TaskTone.Waiting
            "failed" -> "执行失败" to TaskTone.Error
            "idle" -> if (id in results) "已完成" to TaskTone.Complete else "空闲" to TaskTone.Neutral
            else -> continue
        }
        tasks[id] = TaskRow(Continuation(id, vm.threadTitle(thread), vm.threadProjectId(thread), state,
            updated = thread.optLong("updated").takeIf { it > 0 }), tone)
    }
    return tasks.values.toList()
}

@Composable
internal fun TaskBoard(vm: WorkbenchModel) {
    val rows = taskRows(vm)
    if (rows.isEmpty()) return
    val controls = vm.taskControls
    val filters = listOf("最近" to rows,
        "待跟进" to rows.filter { it.tone == TaskTone.Waiting || it.tone == TaskTone.Error },
        "已关注" to rows.filter { it.item.id in controls.followed })
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable(selected, query) { mutableIntStateOf(0) }
    val matches = filters[selected].second.filter { row ->
        query.isBlank() || listOf(row.item.title, vm.projectName(row.item.project), row.item.state)
            .any { it.contains(query.trim(), ignoreCase = true) }
    }
    val last = (matches.size - 1).coerceAtLeast(0) / 5
    val index = minOf(last, page)
    Panel(Modifier.fillMaxWidth().testTag("taskBoard")) {
        TaskPanelHeading("会话任务", Icons.Outlined.PendingActions) {
            IconButton(onClick = { searching = !searching; query = "" }) {
                if (searching) Icon(Icons.Outlined.Close, "关闭任务搜索") else Icon(Icons.Outlined.Search, "搜索任务")
            }
        }
        if (searching) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().testTag("taskQuery"),
            placeholder = { Text("搜索标题、工作区或状态") }, singleLine = true)
        ActionRow {
            filters.forEachIndexed { i, (name, items) ->
                FilterChip(selected == i, onClick = { selected = i }, label = { Text("$name ${items.size}") },
                    modifier = Modifier.testTag("taskFilter-$i"))
            }
        }
        if (!vm.serverDataConnected) Text("连接恢复后更新状态", color = Amber)
        if (matches.isEmpty()) Text(when {
            query.isNotBlank() -> "未找到匹配的任务"
            selected == 1 -> "最近的会话中没有待跟进事项"
            else -> "点亮星标，方便在本机找回常用会话"
        }, color = Muted)
        for ((item, tone) in matches.drop(index * 5).take(5)) {
            val star = item.id in controls.followed
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clickable(enabled = vm.serverDataConnected && !vm.busy, onClickLabel = "查看会话") {
                    vm.openContinuation(item)
                }.padding(vertical = 6.dp).testTag("taskRow-${item.id}"), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        Text(vm.projectName(item.project) + (item.updated?.let { " · ${whenText(it)}" } ?: ""),
                            color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    }
                    TaskBadge(item.state, if (vm.serverDataConnected) tone else TaskTone.Neutral)
                }
                if (item.updated != null) {
                    val target = ResumeTarget(item.id, item.updated, item.title)
                    if (vm.canResume(target)) ResumeButton(vm, target)
                }
                IconToggleButton(checked = star, onCheckedChange = { controls.follow(item.id) },
                    modifier = Modifier.testTag("follow-${item.id}")) {
                    Icon(if (star) Icons.Outlined.Star else Icons.Outlined.StarBorder, if (star) "取消关注" else "关注",
                        tint = if (star) Amber else Muted)
                }
            }
        }
        if (last > 0) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { page = index - 1 }, enabled = index > 0) { Text("上一页") }
            Text("${index + 1} / ${last + 1}", color = Muted)
            TextButton(onClick = { page = index + 1 }, enabled = index < last) { Text("下一页") }
        }
        Text("按会话显示最近 100 条中的最新状态 · 关注仅保存在本机", color = Muted,
            style = MaterialTheme.typography.bodySmall)
    }
}
