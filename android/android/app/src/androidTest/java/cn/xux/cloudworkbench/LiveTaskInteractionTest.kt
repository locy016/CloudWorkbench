package cn.xux.cloudworkbench

import android.content.Intent
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Explicit real-task opt-in only. Never steer or interrupt an existing conversation. */
@RunWith(AndroidJUnit4::class)
class LiveTaskInteractionTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun steerThenStopOwnTask() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        assumeTrue(context.packageName.endsWith(".acceptance") &&
            InstrumentationRegistry.getArguments().getString("liveTasks") == "true")
        val activity = instrument.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        try {
            val vm = compose.runOnIdle {
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                ViewModelProvider(activity)[WorkbenchModel::class.java]
            }
            compose.waitUntil(60_000) { vm.serverDataConnected && vm.supportsSteer }
            val existing = compose.runOnIdle {
                check(vm.activeThread == null && vm.pendingApprovals.isEmpty())
                vm.threads.map { it.getString("id") }.toSet()
            }
            compose.openWorkbenchTab("会话")
            compose.onNodeWithTag("project-对话").performClick()
            compose.onNodeWithTag("newChat").performClick()
            if (vm.projectId != "cloud-assistant") {
                compose.onNodeWithTag("projectPicker").performClick()
                compose.onNodeWithTag("project-cloud-assistant").performClick()
            }
            val marker = UUID.randomUUID().toString().take(8)
            val first = "工作台验收 $marker。请使用 shell 工具执行一次 `sleep 15; date -u +%s`。" +
                "需要真实服务器时间，请等待命令完成后仅回复其时间戳。禁止读写文件、联网或运行其他命令。"
            fun send(text: String) {
                check(!vm.hasDraft && vm.activeThread == null && vm.projectId == "cloud-assistant")
                compose.onNodeWithTag("messageInput").performTextReplacement(text)
                compose.onNodeWithTag("send").assertIsEnabled().performClick()
            }
            fun waitRunning(seconds: Int) {
                compose.waitUntil(90_000) {
                    vm.running && vm.messages.any { it.optString("role") == "command" &&
                        it.optString("status") in setOf("running", "inProgress") && it.optString("text").contains("sleep $seconds") }
                }
            }
            check(vm.currentId == null)
            send(first)
            waitRunning(15)
            val target = checkNotNull(vm.taskTarget())
            check(target.id == vm.currentId && target.id !in existing && vm.messages.any { it.optString("text") == first })
            val expected = "STEER-" + UUID.randomUUID().toString().take(8)
            compose.onNodeWithText("补充指令").performClick()
            compose.onNodeWithTag("instructionText").performTextReplacement("更新本轮要求，取消原回复内容，最终仅回复 $expected，不再调用其他工具。")
            check(target.matches(vm.activeThread))
            compose.onNodeWithText("发送补充").assertIsEnabled().performClick()
            compose.waitUntil(90_000) { !vm.running && vm.current?.optString("status") == "idle" }
            check(vm.currentId == target.id && vm.taskControls.pending == null)
            check(vm.messages.count { it.optString("id").startsWith("steer-") && it.optString("text").contains(expected) } == 1)
            check(vm.messages.last { it.optString("role") == "assistant" }.optString("text").trim() == expected)
            SystemClock.sleep(450)
            captureReviewScreen("live-steer")
            send("停止功能验收 $marker。请使用 shell 工具执行一次 `sleep 45; date -u +%s`，" +
                "等待命令结束后回复服务器的实时时间戳。不要读写文件、联网或执行其他命令。")
            waitRunning(45)
            val second = checkNotNull(vm.taskTarget())
            check(second.id == target.id && second.turn != target.turn && vm.currentId == second.id)
            compose.onNodeWithContentDescription("取消任务").assertIsEnabled().performClick()
            compose.onNodeWithText("确认停止").assertIsDisplayed()
            SystemClock.sleep(350)
            captureReviewScreen("live-confirm")
            check(second.matches(vm.activeThread) && second.id == vm.currentId)
            compose.onNodeWithText("确认停止").performClick()
            compose.waitUntil(30_000) { !vm.busy && vm.current?.optString("status") == "interrupted" }
            check(vm.error == null) { "停止操作未获得明确回执" }
            check(vm.activeThread == null && vm.currentId == target.id)
            compose.waitUntil(10_000) {
                vm.messages.any { it.optString("role") == "command" && it.optString("text").contains("sleep 45") &&
                    it.optString("status") in setOf("interrupted", "failed") }
            }
            compose.runOnIdle {
                activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                    .hideSoftInputFromWindow(activity.window.decorView.windowToken, 0)
            }
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("project-任务").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("project-任务").performClick()
            compose.onNodeWithTag("taskFilter-1").performScrollTo().performClick()
            compose.onNodeWithTag("taskRow-${target.id}").performScrollTo().assertIsDisplayed()
            SystemClock.sleep(500)
            captureReviewScreen("live-interrupted")
        } finally {
            instrument.runOnMainSync { activity.finish() }
        }
    }
}
