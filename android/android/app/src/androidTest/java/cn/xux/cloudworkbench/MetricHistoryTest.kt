package cn.xux.cloudworkbench

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class MetricHistoryTest {
    private val instrument = InstrumentationRegistry.getInstrumentation()
    private val context = instrument.targetContext
    private val now = 1_800_000_000_000L
    private val point = MetricSample(now, 28.5, 46.0, .43, 2, 83120, 0)

    @Test fun historySurvivesReopenWithoutDuplicatesOrOutOfRangeValues() {
        val file = File(context.cacheDir, "metrics-${UUID.randomUUID()}.sqlite")
        try {
            assertEquals(listOf(point), loadMetrics(file, point, now))
            assertEquals(listOf(point), loadMetrics(file, point, now))
            assertEquals(listOf(point), loadMetrics(file, null, now))
            assertEquals(listOf(point), loadMetrics(file, point.copy(time = now + 1, disk = 120.0), now))
            assertEquals(listOf(point), loadMetrics(file, point.copy(time = now + 6_000), now))
            assertEquals(emptyList<MetricSample>(), loadMetrics(file, null, now + HISTORY_DAY + 1))
        } finally {
            SQLiteDatabase.deleteDatabase(file)
        }
    }

    @Test fun bucketsAverageMeasurementsAndKeepMissingTimeEmpty() {
        val samples = listOf(point.copy(time = now - 122_000), point.copy(time = now - 22_000, load = .17), point)
        val buckets = metricBuckets(samples, MetricWindow.Short, now)
        assertEquals(30, buckets.size)
        assertEquals(29, MetricWindow.Short.binAt(now, now))
        assertEquals(28, MetricWindow.Short.binAt(now, now + 45_000L))
        assertNull(MetricWindow.Short.binAt(now, now + 900_001L))
        assertEquals(2, buckets.count { it != null })
        assertNull(buckets[28])
        assertEquals(.30, buckets.last()!!.load, .00001)
        assertFalse(buckets.last()!!.continuousAfter(buckets[25]!!))
        assertFalse(MetricBucket(listOf(point.copy(uptime = 0))).continuousAfter(MetricBucket(listOf(samples[1]))))
        for (window in MetricWindow.entries) {
            assertEquals(3, metricBuckets(samples, window, now).sumOf { it?.points?.size ?: 0 })
        }
    }

    @Test fun upgradeClearsOnlyRetiredSelectionDraftsAndShortcut() {
        val prefs = context.getSharedPreferences("upgrade-${UUID.randomUUID()}", 0)
        val legacy = "digital-business"
        prefs.edit().putBoolean("retired-site-workspace-v2", true)
            .putBoolean("business-site-bookmarks-v2", true)
            .putString("project", legacy).putString("preferred-workspace", legacy)
            .putString("thread-cloud", "old").putString("draft-model:$legacy", "oldModel")
            .putString("draft:new:$legacy", """{"text":"old"}""")
            .putString("draft:old", """{"attempt":{"projectId":"$legacy"}}""")
            .putString("draft:new:cloud-assistant", """{"text":"保留"}""")
            .putString("browserBookmarks", """[{"id":"$legacy","title":"旧入口","url":"https://qiwuli.com/","shortcut":true},
                {"id":"custom","title":"自定义页面","url":"https://qiwuli.com/about/"}]""").commit()
        try {
            repeat(2) {
                instrument.runOnMainSync {
                    val store = ViewModelStore()
                    val vm = WorkbenchModel(context.applicationContext as Application, { Connection() }, Credentials(), prefs)
                    store.put("test", vm)
                    try {
                        assertFalse(prefs.contains("draft:new:$legacy"))
                        assertFalse(prefs.contains("draft:old"))
                        assertFalse(prefs.contains("preferred-workspace"))
                        assertFalse(prefs.contains("draft-model:$legacy"))
                        assertNull(vm.currentId)
                        assertNotEquals(legacy, vm.projectId)
                        assertTrue(prefs.contains("draft:new:cloud-assistant"))
                        assertNull(vm.browserBookmarks.find(legacy))
                        assertEquals("栖物里", vm.browserBookmarks.forUrl("https://qiwuli.com/")?.title)
                        assertEquals("自定义页面", vm.browserBookmarks.find("custom")?.title)
                    } finally { store.clear() }
                }
            }
        } finally { prefs.edit().clear().commit() }
    }
}
