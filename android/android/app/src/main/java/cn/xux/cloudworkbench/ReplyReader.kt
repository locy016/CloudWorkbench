package cn.xux.cloudworkbench

import android.content.Context
import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal fun readingSegments(text: String): List<String> {
    val plain = replyParts(text).joinToString("\n") { part ->
        when (part) {
            is ReplyPart.Code -> "代码见文字回复。"
            is ReplyPart.Rule -> ""
            is ReplyPart.Lines -> part.text.replace(Regex("""^- \[([xX ])] """)) {
                if (it.groupValues[1] == " ") "待办，" else "已完成，"
            }
            is ReplyPart.Table -> part.rows.drop(1).joinToString("。") { row ->
                part.rows.first().zip(row).joinToString("，") { (key, value) -> "$key，$value" }
            }
        }
    }
    val clean = voicePlainText(plain)
    val segments = mutableListOf<String>()
    var position = 0
    while (position < clean.length) {
        var end = minOf(position + 360, clean.length)
        if (end < clean.length) {
            val boundary = clean.lastIndexOfAny(charArrayOf('。', '？', '！', '，', ' '), end - 1)
            if (boundary > position + 140) end = boundary + 1
            if (clean[end - 1].isHighSurrogate()) end--
        }
        segments.add(clean.substring(position, end))
        position = end
    }
    return segments
}

internal class ReplyReader(private val context: Context, private val scope: CoroutineScope, private val report: (String) -> Unit) {
    var reading by mutableStateOf<String?>(null)
        private set
    var progress by mutableStateOf("")
        private set
    private var job: Job? = null

    fun stop() {
        job?.cancel()
        job = null
        reading = null
    }

    fun toggle(id: String, text: String) {
        val previous = reading
        val old = job
        stop()
        if (previous == id) return
        reading = id
        progress = "准备朗读"
        job = scope.launch {
            try {
                old?.join()
                val segments = readingSegments(text)
                check(segments.isNotEmpty()) { "没有可朗读的文字" }
                VoicePlayback(context).use { player ->
                    check(player.prepare()) { "设备暂无可用的离线中文音色，请检查系统文字转语音设置" }
                    var route: Int? = null
                    segments.forEachIndexed { index, segment ->
                        progress = if (segments.size == 1) "朗读中" else "第 ${index + 1} / ${segments.size} 段"
                        val device = player.speak(segment, expectedDeviceId = route)
                        check(device != null) { "朗读已中断，请检查音频输出" }
                        route = device.id
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (reading == id) report(e.message ?: "朗读失败")
            } finally {
                if (reading == id) reading = null
            }
        }
    }
}
