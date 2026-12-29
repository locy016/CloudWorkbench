package cn.xux.cloudworkbench

import android.content.Intent
import android.os.SystemClock
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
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

@RunWith(AndroidJUnit4::class)
class LiveQueueTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun pausedBatchPriorityStopResumeAndDrain() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        assumeTrue(context.packageName.endsWith(".acceptance") &&
            InstrumentationRegistry.getArguments().getString("liveQueue") == "true")
        val activity = instrument.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        try {
            val vm = compose.runOnIdle {
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                ViewModelProvider(activity)[WorkbenchModel::class.java]
            }
            fun queue() = checkNotNull(vm.taskQueue)
            fun awaitReady(condition: () -> Boolean) {
                compose.waitUntil(90_000) { vm.serverDataConnected && !vm.busy && vm.taskQueue != null && condition() }
            }
            fun hideKeyboard() {
                compose.runOnIdle {
                    activity.getSystemService(InputMethodManager::class.java)
                        .hideSoftInputFromWindow(activity.window.decorView.windowToken, 0)
                }
                compose.waitUntil(5_000) { compose.onAllNodesWithTag("project-任务").fetchSemanticsNodes().isNotEmpty() }
            }
            fun tasks() { hideKeyboard(); compose.onNodeWithTag("project-任务").performClick() }
            fun click(tag: String) { compose.onNodeWithTag(tag).performScrollTo().assertIsEnabled().performClick() }
            fun capture(name: String) {
                SystemClock.sleep(500)
                captureReviewScreen(name)
            }
            awaitReady { true }
            check(!queue().paused && queue().items.isEmpty() && vm.activeThread == null)
            val before = vm.threads.map { it.getString("id") }
            val key = "Q-" + UUID.randomUUID().toString().take(8)
            compose.openWorkbenchTab("会话")
            compose.onNodeWithTag("newChat").performClick()
            check(vm.currentId == null && !vm.hasDraft && vm.projectId == "cloud-assistant")
            tasks()
            click("toggleQueue")
            awaitReady { queue().paused }
            compose.onNodeWithText("添加任务").performScrollTo().performClick()
            fun add(text: String, count: Int): String {
                check(vm.activeThread == null && !vm.hasDraft && queue().paused)
                compose.onNodeWithTag("messageInput").performTextReplacement(text)
                compose.onNodeWithTag("send").assertTextEquals("排队").performClick()
                awaitReady { !vm.hasDraft && queue().items.size == count }
                return queue().items.last().requestId
            }
            val low = add("队列验收 $key 低优先级。不要调用工具，仅回复 $key-LOW。", 1)
            val id = checkNotNull(vm.currentId)
            check(id !in before)
            add("队列验收 $key 普通优先级。不要调用工具，仅回复 $key-NORMAL。", 2)
            val high = add("队列验收 $key 高优先级。请用 shell 工具执行一次 `sleep 40; date -u +%s` 读取服务器时间，" +
                "不允许其他命令或文件操作。若本轮被中断，下次收到继续任务的要求时禁止重跑命令，仅回复 $key-RESUMED。", 3)
            tasks()
            click("priority-$low-0")
            awaitReady { queue().items.last().requestId == low }
            click("priority-$high-2")
            awaitReady { queue().items.first().requestId == high }
            check(queue().items.map { it.priority } == listOf(2, 1, 0))
            check(queue().items.all { it.threadId == id })
            click("remove-$low")
            compose.onNodeWithText("保留").performClick()
            compose.onNodeWithTag("toggleQueue").performScrollTo()
            capture("queue-order")
            click("toggleQueue")
            awaitReady { vm.running && vm.messages.any { it.optString("role") == "command" &&
                it.optString("text").contains("sleep 40") && it.optString("status") == "running" } }
            val turn = checkNotNull(vm.taskTarget())
            check(turn.id == id && vm.messages.first { it.optString("role") == "user" }.optString("text").contains(key))
            compose.onNodeWithText("停止任务").performScrollTo().performClick()
            check(turn.matches(vm.activeThread))
            compose.onNodeWithText("确认停止").performClick()
            awaitReady { queue().paused && vm.current?.optString("status") == "interrupted" }
            check(queue().items.size == 2 && vm.error == null)
            compose.onNodeWithTag("project-对话").performClick()
            compose.onNodeWithTag("resume-$id").performClick()
            capture("queue-resume")
            compose.onNodeWithText("确认继续").performClick()
            fun reply(marker: String) = vm.messages.any { it.optString("role") == "assistant" &&
                it.optString("status") == "completed" && it.optString("text").contains(marker) }
            awaitReady { !vm.running && reply("$key-RESUMED") }
            check(vm.currentId == id && queue().paused && queue().items.size == 2)
            tasks()
            click("toggleQueue")
            awaitReady { queue().items.isEmpty() && !vm.running && reply("$key-LOW") }
            val results = vm.messages.filter { it.optString("role") == "assistant" }.map { it.optString("text") }
            check(results.indexOfFirst { it.contains("$key-NORMAL") } in 0 until results.indexOfFirst { it.contains("$key-LOW") })
            check(vm.messages.count { it.optString("role") == "command" } == 1)
            compose.onNodeWithTag("project-对话").performClick()
            capture("queue-results")
        } finally { instrument.runOnMainSync { activity.finish() } }
    }
}
