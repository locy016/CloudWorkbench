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

import androidx.compose.foundation.text.selection.SelectionContainer
import android.widget.Toast
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun InstructionBar(vm: WorkbenchModel) {
    val controls = vm.taskControls
    val pending = controls.pending
    val active = vm.activeThread
    if (pending == null && (active == null || vm.pendingApprovals.isNotEmpty())) return
    val target = pending?.target ?: vm.taskTarget()
    val same = active?.optString("id") == vm.currentId
    val label = when {
        pending != null -> "补充指令待核对 · ${pending.target.title}"
        !vm.serverDataConnected -> "连接恢复后更新任务状态"
        !same -> "其他会话执行中 · ${vm.threadTitle(active!!)}"
        active?.optString("status") == "starting" -> "正在启动 Codex"
        else -> when (vm.messages.lastOrNull()?.optString("role")) {
            "command" -> "执行中 · 最近有命令记录"
            "change" -> "执行中 · 最近有文件变更"
            "assistant" -> "执行中 · Codex 已回复"
            else -> "Codex 执行中"
        }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(Modifier.widthIn(max = 824.dp).fillMaxWidth().padding(horizontal = LocalPagePadding.current),
            color = if (pending != null) WarmSurface else AccentSurface, shape = MaterialTheme.shapes.medium) {
            Row(Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium)
                if (pending != null) TextButton(onClick = { controls.open(pending.target) }) { Text("核对回执") }
                else if (!same) TextButton(onClick = { vm.select(active!!.getString("id")) },
                    enabled = vm.serverDataConnected && !vm.busy) { Text("查看任务") }
                else if (target != null && vm.supportsSteer) SteerButton(vm, target)
            }
        }
    }
}

@Composable
internal fun SteerButton(vm: WorkbenchModel, target: TaskTarget) {
    TextButton(onClick = { vm.reader.stop(); vm.dictation.stop(); vm.taskControls.open(target) },
        enabled = !vm.busy && vm.canSteer(target) && vm.taskControls.pending == null) { Text("补充指令") }
}

@Composable
private fun InstructionVoiceInput(vm: WorkbenchModel, draft: Instruction) {
    val key = draft.requestId
    val speech = vm.dictation
    val context = LocalContext.current
    val controls = vm.taskControls
    val stage = speech.stage.takeIf { speech.owner == key }
    var used by remember(key) { mutableStateOf(false) }
    DisposableEffect(key) { onDispose { speech.discard(key) } }
    fun start() {
        if (controls.editing?.requestId != key || controls.pending != null || !vm.canSteer(draft.target)) return
        vm.reader.stop()
        used = true
        speech.start(key) { text ->
            val current = controls.editing
            val combined = listOf(draft.text, text).filter { it.isNotBlank() }.joinToString("\n")
            if (current?.requestId == key && combined.length <= 4000) {
                controls.editing = current.copy(text = combined)
                true
            } else false
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) start() else controls.notice = "未获得麦克风权限，仍可输入文字"
    }
    TextButton(onClick = {
        when {
            stage != null -> speech.stop(key)
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> start()
            else -> permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }, enabled = !vm.busy && (stage == OfflineDictation.Stage.Listening ||
        (speech.stage == null && vm.canSteer(draft.target)))) {
        Icon(Icons.Outlined.Mic, null)
        Text(when (stage) {
            null -> "语音补充"
            OfflineDictation.Stage.Listening -> "说完了"
            OfflineDictation.Stage.Preparing -> "正在准备…"
            OfflineDictation.Stage.Finishing -> "正在整理…"
        })
    }
    if (stage != null) Text(speech.partial.ifBlank { "识别后可编辑，确认后才发送" }, color = Muted)
    if (used) speech.error?.let { Text(it, color = Amber) }
}

@Composable
internal fun TaskDialogs(vm: WorkbenchModel) {
    val controls = vm.taskControls
    val context = LocalContext.current
    LaunchedEffect(controls.accepted) {
        if (controls.accepted != null) {
            Toast.makeText(context, "Codex 已接收补充指令", Toast.LENGTH_SHORT).show()
            controls.accepted = null
        }
    }
    controls.stopping?.let { target ->
        val current = target.matches(vm.activeThread)
        AlertDialog(onDismissRequest = { controls.stopping = null }, title = { Text("停止当前任务？") },
            text = { Text(if (current) "将停止「${target.title}」本轮执行。已产生的会话记录会保留。" else "原任务已结束或切换。") },
            confirmButton = { TextButton(onClick = { controls.stopping = null; vm.stopTask(target) },
                enabled = current && !vm.busy && vm.serverDataConnected) { Text("确认停止") } },
            dismissButton = { TextButton(onClick = { controls.stopping = null }) { Text("返回") } })
    }
    val draft = controls.editing ?: return
    val checking = controls.pending != null
    val available = vm.canSteer(draft.target)
    var forgetting by remember(draft.requestId) { mutableStateOf(false) }
    val recording = vm.dictation.stage != null && vm.dictation.owner == draft.requestId
    fun dismiss() { if (!vm.busy) controls.editing = null }
    AlertDialog(onDismissRequest = ::dismiss, title = { Text(if (checking) "核对补充指令" else "补充指令") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(draft.target.title, style = MaterialTheme.typography.titleSmall)
                Text(when {
                    checking -> "仅查询这条指令的回执，不会重复发送。"
                    !available -> "当前轮次已不可用或等待确认，文本可复制。"
                    else -> "发给正在执行的 Codex。已经完成的操作不会撤销。"
                }, color = Muted)
                if (checking) SelectionContainer { Text(draft.text) } else {
                    OutlinedTextField(draft.text, { if (it.length <= 4000) controls.editing = draft.copy(text = it) },
                        Modifier.fillMaxWidth().testTag("instructionText"), enabled = !vm.busy && !recording, minLines = 2, maxLines = 5,
                        placeholder = { Text("补充要求或调整方向") }, supportingText = { Text("${draft.text.length} / 4000") })
                    InstructionVoiceInput(vm, draft)
                    if (draft.text.isBlank() && !vm.busy && !recording) ActionRow {
                        listOf("先汇报进展", "只检查，暂时不要修改").forEach { prompt ->
                            OutlinedButton(onClick = { controls.editing = draft.copy(text = prompt) }) { Text(prompt) }
                        }
                    }
                }
                controls.notice?.let { Text(it, color = Amber) }
                if (checking && !vm.busy) {
                    if (forgetting) Text("移除后将无法继续核对。已发出的指令仍可能生效。", color = Amber)
                    TextButton(onClick = {
                        if (forgetting) { controls.clearPending(); dismiss() } else forgetting = true
                    }) { Text(if (forgetting) "确认移除本机记录" else "放弃核对") }
                }
            }
        }, confirmButton = {
            Button(onClick = { vm.submitInstruction(draft, checking) }, enabled = !vm.busy &&
                if (checking) vm.supportsSteer && vm.serverDataConnected else available && !recording && draft.text.isNotBlank()) {
                Text(if (vm.busy) "处理中…" else if (checking) "查询回执" else "发送补充")
            }
        }, dismissButton = { TextButton(onClick = ::dismiss, enabled = !vm.busy) { Text("关闭") } })
}
