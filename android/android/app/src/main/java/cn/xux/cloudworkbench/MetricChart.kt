package cn.xux.cloudworkbench

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

private val LoadColor = Color(0xFFAE550D)
private val MemoryColor = Color(0xFF4688DE)
private val DiskColor = Color(0xFF15867E)
private fun percent(n: Double) = String.format(Locale.US, "%.1f%%", n)
private fun loadText(n: Double) = String.format(Locale.US, "%.2f", n)
private fun clock(ms: Long, short: Boolean = false) =
    SimpleDateFormat(if (short) "HH:mm" else "HH:mm:ss", Locale.CHINA).format(Date(ms))

@Composable internal fun MetricHistoryPanel(samples: List<MetricSample>, live: Boolean, storageError: Boolean) {
    var window by rememberSaveable { mutableStateOf(MetricWindow.Short) }
    var disk by rememberSaveable { mutableStateOf(false) }
    var records by rememberSaveable { mutableStateOf(false) }
    var now by remember(samples) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(samples) {
        while (true) {
            delay(15_000)
            now = System.currentTimeMillis()
        }
    }
    val valid = remember(samples, now) { samples.filter { it.valid(now) } }
    val last = valid.lastOrNull()?.time ?: 0L
    val end = maxOf(now, last)
    val buckets = remember(valid, window, end) { metricBuckets(valid, window, end) }
    var selectedTime by remember(window) { mutableStateOf<Long?>(null) }
    val selected = selectedTime?.let { window.binAt(it, end) } ?: buckets.indexOfLast { it != null }
    val barColor = if (disk) DiskColor else MemoryColor
    val metric = if (disk) "磁盘" else "内存"
    val cap = maxOf(1.0, ceil(buckets.maxOfOrNull { it?.load ?: 0.0 } ?: 0.0))
    val count = buckets.sumOf { it?.points?.size ?: 0 }
    Panel(Modifier.fillMaxWidth().testTag("metricHistory")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("运行趋势", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { records = true }, enabled = valid.isNotEmpty(),
                modifier = Modifier.testTag("metricRecords")) { Text("历史记录 · ${valid.size}") }
        }
        if (storageError) Text("本机历史存储暂不可用", color = Amber, style = MaterialTheme.typography.bodySmall)
        if (!live && valid.isNotEmpty()) Text("历史数据 · 最近采集 ${whenText(last)}",
            modifier = Modifier.testTag("metricsOffline"), color = Amber, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricWindow.entries.forEach { range ->
                FilterChip(selected = window == range, onClick = { window = range }, label = { Text(range.label) },
                    modifier = Modifier.testTag("range-${range.name}"))
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false, true).forEach { useDisk ->
                val color = if (useDisk) DiskColor else MemoryColor
                Surface(onClick = { disk = useDisk }, shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag(if (useDisk) "diskBars" else "memoryBars"),
                    color = if (disk == useDisk) color.copy(alpha = .12f) else Color.Transparent) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.size(9.dp, 12.dp).background(if (disk == useDisk) color else Outline, RoundedCornerShape(2.dp)))
                        Text(if (useDisk) "磁盘占用" else "内存占用", color = if (disk == useDisk) Ink else Muted,
                            fontSize = 12.sp, fontWeight = if (disk == useDisk) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
            Box(Modifier.size(16.dp, 3.dp).background(LoadColor, RoundedCornerShape(2.dp)))
            Text("1 分钟负载", color = LoadColor, fontSize = 12.sp)
        }
        if (count == 0) {
            Text(if (valid.isEmpty()) "还没有有效样本。连接后开始在本机记录。" else "该时段没有样本，可切换到更长时段。",
                style = MaterialTheme.typography.bodyMedium, color = Muted, modifier = Modifier.padding(vertical = 18.dp))
        } else {
            Row(Modifier.fillMaxWidth().height(168.dp), verticalAlignment = Alignment.CenterVertically) {
                Axis(listOf("100%", "50%", "0%"), Muted)
                Canvas(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 6.dp, vertical = 10.dp)
                    .testTag("metricPlot").semantics { contentDescription = "${window.label}，$count 条记录，${metric}占用柱形与系统负载折线" }
                    .pointerInput(window, end) {
                        detectTapGestures { pos ->
                            val index = (pos.x * buckets.size / size.width).toInt().coerceIn(buckets.indices)
                            selectedTime = if (index == buckets.indexOfLast { it != null }) null
                                else buckets[index]?.points?.last()?.time
                                    ?: end - window.span + (2 * index + 1) * window.span / (2 * window.count)
                        }
                    }) {
                    val step = size.width / buckets.size
                    val barWidth = step * .62f
                    for (i in 0..4) {
                        val y = size.height * i / 4
                        drawLine(Outline, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                    }
                    buckets.forEachIndexed { i, bucket ->
                        if (i == selected) drawRect(AccentSurface, Offset(i * step, 0f), Size(step, size.height))
                        if (bucket == null) return@forEachIndexed
                        val h = size.height * ((if (disk) bucket.disk else bucket.memory) / 100).toFloat()
                        drawRoundRect(barColor.copy(alpha = if (i == selected) 1f else .67f),
                            Offset((i + .5f) * step - barWidth / 2, size.height - h), Size(barWidth, h),
                            cornerRadius = CornerRadius(2.dp.toPx()))
                    }
                    fun position(i: Int, bucket: MetricBucket) =
                        Offset((i + .5f) * step, size.height * (1 - bucket.load / cap).toFloat())
                    buckets.forEachIndexed { i, bucket ->
                        if (bucket == null) return@forEachIndexed
                        val pos = position(i, bucket)
                        val prev = buckets.getOrNull(i - 1)
                        if (prev != null && bucket.continuousAfter(prev)) {
                            drawLine(LoadColor, position(i - 1, prev), pos, 2.dp.toPx(), StrokeCap.Round)
                        }
                        drawCircle(LoadColor, if (i == selected) 4.dp.toPx() else 2.2.dp.toPx(), pos)
                        if (i == selected) drawCircle(Color.White, 1.7.dp.toPx(), pos)
                    }
                }
                Axis(listOf(cap.toInt().toString(), loadText(cap / 2), "0"), LoadColor)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 30.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                for (i in 2 downTo 0) Text(clock(end - window.span * i / 2, true), fontSize = 11.sp, color = Muted)
            }
            val bucket = buckets.getOrNull(selected)
            val start = end - window.span + window.span / window.count * selected
            val subtitle = if (bucket == null) "${clock(start)} 起 · 无采集记录"
            else {
                val time = if (bucket.points.size == 1) clock(bucket.points.first().time)
                    else "${clock(start)}–${clock(start + window.span / window.count)}"
                "$time · $metric ${percent(if (disk) bucket.disk else bucket.memory)} · 负载 ${loadText(bucket.load)}"
            }
            Text(subtitle, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 6.dp).testTag("metricSelection"))
            Text("每格 ${window.interval}，取样本均值。点按图表查看，空白表示未采集。",
                color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (records) AlertDialog(onDismissRequest = { records = false },
        title = { Text("近 24 小时 · 本机记录") },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp).testTag("metricLog")) {
                items(valid.asReversed(), key = { it.time }) { point ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("${whenText(point.time).take(5)} ${clock(point.time)}", color = Ink, fontWeight = FontWeight.SemiBold)
                        Text("内存 ${percent(point.memory)}  ·  磁盘 ${percent(point.disk)}  ·  负载 ${loadText(point.load)}",
                            style = MaterialTheme.typography.bodyMedium, color = Ink)
                        Text("${point.cores} 核  ·  已运行 ${point.uptime / 3600} 小时  ·  交换空间 ${bytes(point.swap.toDouble())}",
                            style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                    HorizontalDivider(color = Outline)
                }
            }
        }, confirmButton = { TextButton(onClick = { records = false }) { Text("关闭") } })
}

@Composable private fun Axis(labels: List<String>, tint: Color) {
    Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
        labels.forEach { Text(it, color = tint, fontSize = 11.sp, lineHeight = 20.sp) }
    }
}
