package cn.xux.cloudworkbench

import android.content.Intent
import android.net.ConnectivityManager
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Opt in on the isolated USB build. Only the app's network callback is simulated. */
@RunWith(AndroidJUnit4::class)
class LiveConnectionTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun readsCurrentStatusAgainAfterRouteRecovery() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        assumeTrue(context.packageName.endsWith(".acceptance") &&
            InstrumentationRegistry.getArguments().getString("liveConnection") == "true")
        val start = SystemClock.elapsedRealtime()
        val activity = instrument.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        try {
            val vm = compose.runOnIdle {
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                ViewModelProvider(activity)[WorkbenchModel::class.java]
            }
            fun verify(started: Long, previous: Long): Long {
                try {
                    compose.waitUntil(90_000) { vm.overviewLive && (vm.serverOverview?.sampledAt ?: 0L) > previous }
                } catch (e: Throwable) {
                    throw AssertionError("stage=${vm.progress?.stage}, failure=${vm.connectionFailure}, metricsUnavailable=${vm.overviewUnavailable}", e)
                }
                compose.onNodeWithTag("overviewSampleTime").assertExists()
                compose.onNodeWithTag("service-cloud-workbench").assertExists()
                return compose.runOnIdle {
                    val sample = checkNotNull(vm.serverOverview)
                    assertTrue(vm.serverDataConnected && vm.projects.isNotEmpty())
                    assertTrue(sample.services.any { it.name == "cloud-workbench" && it.state == "active" })
                    assertTrue(sample.services.any { it.name == "ssh" && it.state == "active" })
                    assertEquals("已连接", serverConnectionStatus(vm))
                    Log.i("WorkbenchCheck", "elapsedMs=${SystemClock.elapsedRealtime() - started} projects=${vm.projects.size} " +
                        "sample=${sample.sampledAt} services=${sample.services.size} ageMs=${System.currentTimeMillis() - sample.sampledAt}")
                    sample.sampledAt
                }
            }
            val initial = verify(start, 0)
            compose.waitUntil(10_000) { vm.metricHistory.samples.any { it.time == initial } }
            val actual = checkNotNull(context.getSystemService(ConnectivityManager::class.java).activeNetwork)
            compose.runOnIdle {
                vm.defaultNetworkChanged(null)
                assertEquals("等待网络", serverConnectionStatus(vm))
                assertFalse(vm.overviewLive)
            }
            compose.onNodeWithTag("overviewStale").assertExists()
            compose.onNodeWithTag("metricsOffline").assertTextContains("历史数据", substring = true)
            compose.onNodeWithTag("metricPlot").assertExists()
            compose.onNodeWithTag("service-cloud-workbench").assertDoesNotExist()
            val recovery = SystemClock.elapsedRealtime()
            compose.runOnIdle {
                vm.defaultNetworkChanged(actual.networkHandle)
                assertEquals("重新连接", serverConnectionStatus(vm))
                assertFalse(vm.overviewLive)
            }
            verify(recovery, initial)
            compose.onNodeWithTag("connectionResult").assertExists()
            if (InstrumentationRegistry.getArguments().getString("review") == "true") captureReviewScreen("connection-online")
            compose.waitUntil(10_000) { vm.metricHistory.samples.any { it.time == initial } &&
                vm.metricHistory.samples.last().time > initial }
            compose.onNodeWithTag("metricHistory").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("metricPlot").assertIsDisplayed()
            compose.onNodeWithTag("metricSelection").assertTextContains("内存", substring = true)
            if (InstrumentationRegistry.getArguments().getString("review") == "true") captureReviewScreen("metrics-chart")
            compose.onNodeWithTag("metricPlot").performTouchInput { click(centerRight - androidx.compose.ui.geometry.Offset(8f, 0f)) }
            compose.onNodeWithTag("diskBars").performClick()
            compose.onNodeWithTag("metricSelection").assertTextContains("磁盘", substring = true)
            compose.onNodeWithTag("range-Hour").performClick()
            compose.onNodeWithTag("range-Day").performClick()
            compose.onNodeWithTag("metricRecords").performClick()
            compose.onNodeWithTag("metricLog").assertIsDisplayed()
            if (InstrumentationRegistry.getArguments().getString("review") == "true") {
                SystemClock.sleep(350)
                captureReviewScreen("metrics-history")
            }
            compose.onNodeWithText("关闭").performClick()
            compose.runOnIdle {
                assertTrue(vm.supportsSteer)
                vm.openProject("任务")
            }
            if (vm.threads.isNotEmpty()) {
                compose.onNodeWithTag("taskBoard").performScrollTo().assertIsDisplayed()
                if (InstrumentationRegistry.getArguments().getString("review") == "true") {
                    SystemClock.sleep(400)
                    captureReviewScreen("task-board")
                }
            }
        } finally {
            instrument.runOnMainSync { activity.finish() }
            instrument.waitForIdleSync()
        }
    }
}
