package cn.xux.cloudworkbench

import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class SearchAcceptanceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun verifiedSearchReconnectFollowUpAndCancel() {
        val activity = compose.activity
        val fixture = File(activity.filesDir, "download-ssh-fixture.key")
        assumeTrue("Requires a paired acceptance build", activity.packageName.endsWith(".acceptance") &&
            (fixture.isFile || Vault(activity).load().configured))
        val vm = compose.runOnIdle {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            ViewModelProvider(activity)[WorkbenchModel::class.java]
        }
        compose.runOnIdle {
            if (!vm.connected && !vm.connecting) vm.connect(if (fixture.isFile) fixture.readText() else null)
        }
        compose.waitUntil(60000) { vm.serverDataConnected }
        compose.openWorkbenchTab("实验")
        compose.onNodeWithTag("searchQuery").assertDoesNotExist()
        compose.onNodeWithTag("experimentSearchCard").performClick()

        fun submit(question: String, action: String) {
            if (compose.onAllNodesWithContentDescription("关闭结果").fetchSemanticsNodes().isNotEmpty()) {
                compose.onNodeWithContentDescription("关闭结果").performClick()
            }
            compose.onNodeWithTag("searchQuery").performTextReplacement(question)
            compose.onNodeWithText(action).performClick()
        }
        fun waitFor(vararg states: String) {
            compose.waitUntil(250000) {
                vm.search.job?.optString("state") in states || vm.search.job?.optString("state") == "failed"
            }
            assertTrue(vm.search.job?.optString("error"), vm.search.job?.optString("state") in states)
        }
        submit("用两列对比 SQLite 和 PostgreSQL 的进程架构，仅比较一个维度，各引用一段官方原文。", "搜索")
        compose.onNodeWithContentDescription("关闭结果").assertIsDisplayed()
        compose.onNodeWithText("取消搜索").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭结果").performClick()
        compose.onNodeWithText("查看进度").performClick()
        compose.onNodeWithContentDescription("关闭结果").assertIsDisplayed()
        waitFor("starting", "searching")
        val first = vm.search.job!!.getString("id")
        compose.runOnIdle { vm.disconnect() }
        compose.onNodeWithText("连接恢复后将续接此任务").assertExists()
        compose.runOnIdle { vm.connect() }
        waitFor("done")
        assertEquals(first, vm.search.job!!.getString("id"))
        val result = vm.search.job!!.getJSONObject("result")
        assertEquals("comparison", result.getString("kind"))
        assertTrue(result.getJSONArray("columns").length() >= 2)
        compose.onAllNodesWithTag("source-reference").onFirst().performScrollTo().performClick()
        compose.onNodeWithText("打开原文").performClick()
        compose.onNodeWithText("来源原文").assertIsDisplayed()
        compose.waitUntil(45000) { compose.onAllNodesWithTag("newsReaderBlock").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("toggleNewsReaderLanguage").performClick()
        compose.waitUntil(90000) { compose.onAllNodesWithTag("newsReaderTranslatedBlock").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("toggleNewsReaderLanguage").performClick()
        compose.onNodeWithContentDescription("返回引用来源").performClick()
        compose.onNodeWithContentDescription("关闭来源").assertIsDisplayed()
        compose.onNodeWithText("关闭").performClick()
        compose.onNodeWithContentDescription("关闭结果").performClick()
        compose.onNodeWithTag("searchQuery").performTextReplacement(vm.search.job!!.getString("question"))
        compose.onNodeWithContentDescription("最近结果").assertDoesNotExist()
        compose.onNodeWithText("打开结果").performClick()
        compose.onNodeWithContentDescription("关闭结果").performClick()
        compose.onNodeWithTag("searchQuery").performTextReplacement("新的问题")
        compose.onNodeWithContentDescription("最近结果").performClick()
        compose.onNodeWithContentDescription("关闭结果").assertExists()
        assertEquals(first, vm.search.job!!.getString("id"))
        submit("沿用上面的两种数据库，哪一种在应用进程内运行？给出官方原文，一句话回答。", "追问")
        waitFor("done")
        assertEquals(first, vm.search.job!!.getString("parent"))
        assertTrue(vm.search.job!!.getJSONObject("result").toString().contains("SQLite", ignoreCase = true))
        compose.onNodeWithContentDescription("关闭结果").performClick()
        compose.onNodeWithText("返回原问题").performClick()
        waitFor("done")
        assertEquals(first, vm.search.job!!.getString("id"))
        submit("梳理 SQLite 和 PostgreSQL 的并发模型及历史版本，查阅双方官方文档。", "搜索")
        waitFor("searching")
        compose.onNodeWithText("取消搜索").performClick()
        waitFor("cancelled")
        compose.onNodeWithText("搜索已取消").assertExists()
    }
}
