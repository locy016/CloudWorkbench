package cn.xux.cloudworkbench

import android.os.SystemClock
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

internal fun serverConnectionStatus(vm: WorkbenchModel): String = vm.progress?.let {
    if (it.stage == ConnectionStage.Network) "等待网络" else it.kind.title
} ?: when {
    vm.serverDataConnected -> "已连接"
    vm.connectionBlock != null -> "验证失败"
    vm.connected -> "等待同步"
    !vm.configured -> "尚未配置"
    else -> "离线"
}

@Composable internal fun ConnectionFeedback(vm: WorkbenchModel, compact: Boolean = false) {
    if (vm.serverDataConnected) {
        vm.lastConnection?.let { result ->
            val duration = java.lang.String.format(java.util.Locale.CHINA, "%.1f", result.elapsedMs / 1000.0)
            val retries = if (result.attempts > 1) " · 尝试 ${result.attempts} 次" else ""
            Text("${result.kind.title}成功 · $duration 秒$retries · ${whenText(result.completedAt)}",
                style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.testTag("connectionResult"))
            if (vm.tab == WorkbenchPage.Settings && result.previousFailure != null) {
                Text("恢复前的故障 · ${result.previousFailure}", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        return
    }
    val progress = vm.progress
    if (progress != null) {
        var now by remember(progress) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
        LaunchedEffect(progress) {
            while (true) {
                delay(500)
                now = SystemClock.elapsedRealtime()
            }
        }
        val waiting = progress.stage == ConnectionStage.Network
        val timing = when {
            waiting -> "网络恢复后自动连接"
            progress.retryAt != null -> "${((progress.retryAt - now + 999) / 1000).coerceAtLeast(0)} 秒后重试"
            else -> "已等待 ${(now - progress.since).coerceAtLeast(0) / 1000} 秒"
        }
        val attempt = if (waiting) progress.kind.title else "第 ${progress.attempt} 次尝试"
        val detail = if (progress.retryAt != null) "等待重试" else progress.stage.label
        if (compact) {
            Text("${progress.kind.title} · $detail · $timing", color = Muted,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            return
        }
        Column(Modifier.fillMaxWidth().testTag("connectionProgress"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(detail, style = MaterialTheme.typography.titleMedium, color = Ink, modifier = Modifier.testTag("connectionStage"))
            if (!waiting) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    ConnectionStage.entries.drop(1).forEach { step ->
                        val color = when {
                            step < progress.stage -> Accent
                            step == progress.stage && progress.retryAt != null -> Amber
                            step == progress.stage -> Accent.copy(alpha = .52f)
                            else -> Outline
                        }
                        Box(Modifier.weight(1f).height(4.dp).background(color, RoundedCornerShape(2.dp)))
                    }
                }
            }
            Text("$attempt · $timing", style = MaterialTheme.typography.bodySmall, color = Muted,
                modifier = Modifier.testTag("connectionTiming"))
        }
    }
    vm.connectionFailure?.let {
        Text("最近失败 · ${whenText(vm.connectionFailureAt)} · $it", color = Amber,
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("connectionFailure"))
    }
}

@Composable internal fun ConnectionStatus(vm: WorkbenchModel, compact: Boolean = false) {
    val label = serverConnectionStatus(vm)
    val online = vm.serverDataConnected
    val tracker = vm.transfers
    val transfer = tracker?.foreground?.collectAsState()?.value
    val taskState = vm.activeThread?.optString("status")
    val task = when (taskState) {
        "starting" -> "Codex 正在启动"
        "running" -> "Codex 正在执行"
        "approval" -> "Codex 等待审批"
        else -> null
    }
    val activity = if (online) transfer?.let { transferLabel(it) } ?: task else vm.progress?.let {
        if (it.retryAt != null) "等待重试" else it.stage.label
    }
    var details by rememberSaveable { mutableStateOf(false) }
    Surface(onClick = { details = true }, modifier = Modifier.testTag("connectionDetails"),
        shape = RoundedCornerShape(14.dp),
        color = if (online) AccentSurface else MaterialTheme.colorScheme.surfaceContainerHigh) {
        if (compact) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                Icon(if (online) Icons.Outlined.CloudQueue else Icons.Outlined.CloudOff,
                    contentDescription = listOfNotNull(label, activity, if (online) "传输详情" else "连接详情").joinToString(" · "),
                    tint = if (online) Accent else Muted)
            }
        } else Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Column(Modifier.widthIn(max = 142.dp)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = if (online) Accent else Muted, maxLines = 1)
                activity?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = Muted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("connectionActivity"))
                }
            }
            Icon(Icons.Outlined.ExpandMore, if (online) "传输详情" else "连接详情", Modifier.size(16.dp), tint = Muted)
        }
    }
    if (details && !online) {
        AlertDialog(onDismissRequest = { details = false }, title = { Text(label) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ConnectionFeedback(vm)
                if (vm.progress == null && vm.connectionFailure == null) Text("请在设置中检查工作台连接。")
            }
        }, confirmButton = {
            TextButton(onClick = { details = false }) { Text("关闭") }
        }, dismissButton = {
            if (vm.waitingToRetry) TextButton(onClick = vm::retryNow) { Text("立即重试") }
        })
    } else if (details && tracker != null) {
        TransferDetails(tracker, label, task.takeIf { online }) { details = false }
    }
}

@Composable internal fun transferLabel(entry: TransferEntry): String = when (entry.phase) {
    TransferPhase.Uploading -> "上传附件 ${transferSize(entry.sent)} / ${transferSize(entry.uploadSize)}"
    TransferPhase.Waiting -> "等待服务器响应"
    TransferPhase.Receiving -> "正在接收 ${transferSize(entry.received)}"
}

@Composable internal fun transferSize(bytes: Long) = Formatter.formatShortFileSize(LocalContext.current, bytes)
