package cn.xux.cloudworkbench

import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

internal const val HISTORY_DAY = 86_400_000L
internal data class MetricSample(
    val time: Long, val memory: Double, val disk: Double, val load: Double,
    val cores: Int, val uptime: Long, val swap: Long
) {
    fun valid(now: Long) = time in (now - HISTORY_DAY)..(now + 5_000L) &&
        memory in 0.0..100.0 && disk in 0.0..100.0 && load.isFinite() && load >= 0 &&
        cores > 0 && uptime >= 0 && swap >= 0

    companion object {
        fun from(overview: ServerOverview): MetricSample {
            val s = overview.metrics
            val memory = s.getJSONObject("memory")
            val disk = s.getJSONObject("disk")
            val used = disk.optDouble("used", disk.getDouble("total") - disk.getDouble("available"))
            return MetricSample(overview.sampledAt,
                memory.getDouble("used") / memory.getDouble("total") * 100,
                used / disk.getDouble("total") * 100, s.getJSONArray("load").getDouble(0),
                s.getInt("cpus"), s.getLong("uptime"), s.getJSONObject("swap").getLong("used"))
        }
    }
}

// One row per server timestamp. Only numeric counters are written to the device.
internal class MetricHistory(private val file: File?, private val scope: CoroutineScope) {
    private val lock = Mutex()
    var samples by mutableStateOf<List<MetricSample>>(emptyList()); private set
    var storageError by mutableStateOf(false); private set

    init { if (file != null) update(null) }

    fun record(overview: ServerOverview) = update(MetricSample.from(overview))

    private fun update(point: MetricSample?) {
        scope.launch {
            lock.withLock {
                val now = System.currentTimeMillis()
                if (point != null && !point.valid(now)) return@withLock
                fun inMemory() = (samples + listOfNotNull(point)).filter { it.valid(now) }
                    .distinctBy { it.time }.sortedBy { it.time }.takeLast(5760)
                try {
                    samples = if (file == null) inMemory() else withContext(Dispatchers.IO) {
                        loadMetrics(file, point, now)
                    }
                    storageError = false
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    samples = inMemory()
                    storageError = true
                }
            }
        }
    }
}

internal fun loadMetrics(file: File, point: MetricSample?, now: Long): List<MetricSample> =
    SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
        db.execSQL("CREATE TABLE IF NOT EXISTS samples(t INTEGER PRIMARY KEY,mem REAL,disk REAL,load REAL,cores INTEGER,uptime INTEGER,swap INTEGER)")
        db.transaction {
            if (point != null && point.valid(now)) {
                db.execSQL("INSERT OR IGNORE INTO samples VALUES(?,?,?,?,?,?,?)",
                    arrayOf(point.time, point.memory, point.disk, point.load, point.cores, point.uptime, point.swap))
            }
            db.execSQL("DELETE FROM samples WHERE t < ? OR t > ?", arrayOf(now - HISTORY_DAY, now + 5_000))
            db.execSQL("DELETE FROM samples WHERE t IN (SELECT t FROM samples ORDER BY t DESC LIMIT -1 OFFSET 5760)")
        }
        db.rawQuery("SELECT t,mem,disk,load,cores,uptime,swap FROM samples ORDER BY t", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val sample = MetricSample(cursor.getLong(0), cursor.getDouble(1), cursor.getDouble(2),
                        cursor.getDouble(3), cursor.getInt(4), cursor.getLong(5), cursor.getLong(6))
                    if (sample.valid(now)) add(sample)
                }
            }
        }
    }

internal enum class MetricWindow(val label: String, val span: Long, val count: Int, val interval: String) {
    Short("15 分钟", 900_000L, 30, "30 秒"),
    Hour("1 小时", 3_600_000L, 30, "2 分钟"),
    Day("24 小时", HISTORY_DAY, 24, "1 小时")
}

internal data class MetricBucket(val points: List<MetricSample>) {
    val memory = points.map { it.memory }.average()
    val disk = points.map { it.disk }.average()
    val load = points.map { it.load }.average()
    fun continuousAfter(previous: MetricBucket): Boolean {
        val a = previous.points.last()
        val b = points.first()
        return b.time - a.time <= 45_000 && b.uptime >= a.uptime
    }
}

internal fun MetricWindow.binAt(time: Long, end: Long): Int? {
    val start = end - span
    if (time !in start..end) return null
    return ((time - start) * count / span).toInt().coerceAtMost(count - 1)
}

internal fun metricBuckets(samples: List<MetricSample>, window: MetricWindow, end: Long): List<MetricBucket?> {
    val bins = List(window.count) { mutableListOf<MetricSample>() }
    for (s in samples) {
        val index = window.binAt(s.time, end) ?: continue
        bins[index].add(s)
    }
    return bins.map { it.takeIf { points -> points.isNotEmpty() }?.let(::MetricBucket) }
}
