package cn.xux.cloudworkbench

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.CompletableDeferred
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.io.File

@RunWith(AndroidJUnit4::class)
class ReconnectionTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrument = InstrumentationRegistry.getInstrumentation()
    private val app = instrument.targetContext.applicationContext as Application
    private val prefs = app.getSharedPreferences("reconnect-test", 0)
    private val models = ViewModelStore()
    private val gateway = GatewayFixture()
    private lateinit var model: WorkbenchModel

    @Before
    fun setUp() {
        onMain {
            prefs.edit().clear().putString("thread-cloud", THREAD).commit()
            model = WorkbenchModel(app, gateway::newConnection, Credentials("fixture"), prefs)
            models.put("workbench", model)
            model.foreground(true)
        }
        await { model.hostOnline && model.currentId == THREAD }
    }

    @After
    fun tearDown() {
        onMain {
            model.foreground(false)
            models.clear()
            prefs.edit().clear().commit()
        }
    }

    @Test
    fun businessErrorsLeaveSshManagementConnectedAndRecoverAutomatically() {
        val attempts = onMain { gateway.connects }
        for (failure in listOf(GatewayException(503, "Unavailable"), GatewayException(403, "Denied"),
            GatewayPayloadException(org.json.JSONException("Invalid JSON")))) {
            onMain { gateway.businessFailure = failure }
            await { !model.hostOnline }
            onMain {
                assertTrue(model.connected)
                assertEquals(null, model.connectionBlock)
                assertEquals(attempts, gateway.connects)
            }
            onMain { gateway.businessFailure = null }
            await { model.hostOnline }
        }
    }

    @Test
    fun reconnectsAndUsesReceiptWhenExecutionFailedAndTheMessageIsOutsideTheWindow() {
        onMain {
            model.draft = "一条任务"
            gateway.dropNextResponse = true
            model.send()
        }
        await { model.reconnecting && !model.connected && gateway.connects >= 2 }
        onMain {
            assertEquals(THREAD, model.currentId)
            assertEquals("一条任务", model.draft)
            assertEquals(1, gateway.posted.size)
            gateway.threadStatus = "failed"
            gateway.hideReceiptMessages = true
            gateway.available = true
            recreateModel()
        }
        await { model.hostOnline && !model.reconnecting }
        onMain {
            assertEquals(THREAD, model.currentId)
            assertEquals("failed", model.current?.getString("status"))
            assertTrue(model.messages.isEmpty())
            assertEquals("", model.draft)
            assertEquals(1, gateway.posted.size)
            assertEquals("服务器已接收", model.submissionHint)
        }
    }

    @Test
    fun unknownSubmissionChecksHistoryWithoutPostingAgain() {
        onMain {
            model.draft = "读取项目"
            gateway.dropNextResponse = true
            model.send()
        }
        await { model.reconnecting && gateway.posted.size == 1 }
        onMain {
            gateway.uncertain = true
            gateway.available = true
            recreateModel()
        }
        await { model.hostOnline && model.needsReceiptCheck }
        onMain { model.send() }
        await { !model.busy && model.submissionHint == "受理结果未明，请核对会话" }
        onMain {
            assertEquals(1, gateway.posted.size)
            assertEquals("读取项目", model.draft)
            gateway.uncertain = false
            model.send()
        }
        await { model.draft.isEmpty() }
        onMain { assertEquals(1, gateway.posted.size) }
    }

    @Test
    fun refusedSshShowsTheFailedStageAndCanWakeTheRetry() {
        onMain {
            gateway.available = false
            recreateModel()
        }
        await { model.waitingToRetry }
        onMain {
            assertEquals("连接 SSH · 连接被拒绝", model.connectionFailure)
            assertTrue(model.connectionFailureAt > 0L)
            gateway.available = true
            model.retryNow()
            model.retryNow()
        }
        await { model.hostOnline && !model.reconnecting }
        onMain { assertEquals(null, model.connectionFailure) }
    }

    @Test
    fun keepsUnreceivedDraftAndReusesRequestIdOnlyWhenUserRetries() {
        val photo = File(File(app.cacheDir, "camera").apply { mkdirs() }, "reconnect-draft.png")
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        try {
            photo.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
        onMain {
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.camera", photo)
            model.importImages(model.draftKey, listOf(uri), photo)
        }
        await { !model.importingAttachment && model.draftImages.size == 1 }
        val imageId = onMain { model.draftImages.single().upload.localId }
        assertFalse(photo.exists())
        onMain {
            model.draft = "保留草稿"
            gateway.dropNextBeforeReceipt = true
            model.send()
        }
        await { model.reconnecting && gateway.posted.size == 1 }
        onMain {
            gateway.available = true
            recreateModel()
        }
        await { model.hostOnline && !model.reconnecting }
        onMain {
            assertEquals(THREAD, model.currentId)
            assertEquals("保留草稿", model.draft)
            assertEquals(imageId, model.draftImages.single().upload.localId)
            assertTrue(model.draftImages.single().upload.file.exists())
            assertEquals("服务器未收到，可手动重试", model.submissionHint)
            assertEquals("可重试", model.continuations.single().state)
            assertEquals(1, gateway.posted.size)
            assertTrue(model.messages.isEmpty())
            model.send()
        }
        await { !model.busy && model.messages.size == 1 }
        onMain {
            assertEquals(2, gateway.posted.size)
            assertEquals(gateway.posted.first(), gateway.posted.last())
            assertEquals(1, gateway.uploads)
            assertEquals("", model.draft)
            assertEquals(emptyList<DraftImage>(), model.draftImages)
        }
    }

    @Test
    fun aStalledOrFailedOverviewDoesNotBlockConversationAndApprovalSync() {
        val metrics = CompletableDeferred<JSONObject>()
        onMain {
            gateway.metrics = metrics
            gateway.overviewApprovals = JSONArray().put(gateway.approval("other-approval", "只读检查"))
            recreateModel()
        }
        await { gateway.metricsRequests > 0 && model.hostOnline && model.pendingApprovals.size == 1 }
        metrics.completeExceptionally(GatewayException(503, "Metrics failed"))
        await { model.overviewUnavailable }
        onMain {
            assertTrue(model.connected && model.hostOnline)
            assertEquals("other-approval", model.pendingApprovals.single().getString("id"))
            model.openContinuation(model.continuations.first())
        }
        await { model.focusedApprovalId == "other-approval" && !model.busy }
        onMain { model.answer(model.approvals.single(), "decline") }
        await { model.hostOnline && model.approvals.isEmpty() }
        onMain { assertEquals(listOf("other-approval"), gateway.decisions) }
    }

    @Test
    fun overviewRefreshShowsNewTimeAndKeepsLastSampleAndIncidentsWhenDisconnected() {
        val captured = System.currentTimeMillis() - 20_000L
        onMain {
            gateway.overviewSample = gateway.overview(captured)
            recreateModel()
        }
        await { model.overviewLive }
        val activity = instrument.startActivitySync(Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        try {
            onMain { activity.setContent { WorkbenchTheme { Workbench(model) } } }
            val time = compose.onNodeWithTag("overviewSampleTime")
            val initial = time.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text
            fun serviceY(name: String) = compose.onNodeWithTag("service-$name").fetchSemanticsNode().positionInRoot.y
            assertTrue(serviceY("tuned") < serviceY("chrony"))
            assertTrue(serviceY("chrony") < serviceY("ssh"))
            compose.onNodeWithTag("overviewIncidents").performScrollTo().assertExists()
            val refresh = compose.onNodeWithTag("overviewRefresh")
            val automatic = onMain {
                gateway.overviewSample = gateway.overview(captured + 20_000L)
                gateway.manualMetricsRequests
            }
            refresh.performScrollTo().performClick()
            await { model.serverOverview?.sampledAt == captured + 20_000L && model.overviewLive }
            onMain { assertEquals(automatic + 1, gateway.manualMetricsRequests) }
            val updated = time.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text
            assertTrue(updated != initial)
            onMain { gateway.metrics = CompletableDeferred<JSONObject>().also { it.completeExceptionally(GatewayException(503, "Metrics failed")) } }
            refresh.performScrollTo().performClick()
            await { model.overviewUnavailable && !model.overviewRefreshing }
            compose.onNodeWithTag("overviewStale").assertTextEquals("上次采集状态")
            time.assertTextEquals(updated)
            compose.onNodeWithTag("service-ssh").assertDoesNotExist()
            compose.onNodeWithText("运行指标").assertDoesNotExist()
            compose.onNodeWithTag("toggleOverviewHistory").performScrollTo().performClick()
            compose.onNodeWithText("当时运行中").assertExists()
            compose.onNodeWithText("上次运行指标").assertExists()
            compose.onNodeWithText("运行中").assertDoesNotExist()
            onMain {
                model.disconnect()
                recreateModel()
                activity.setContent { WorkbenchTheme { Workbench(model) } }
            }
            compose.onNodeWithTag("overviewStale").assertTextEquals("上次采集状态")
            time.assertTextEquals(updated)
            compose.onNodeWithTag("overviewRefresh").assertIsNotEnabled()
            onMain {
                assertFalse(model.overviewLive)
                assertEquals("tuned", model.serverOverview?.incidents?.single()?.service?.name)
            }
        } finally {
            onMain { activity.finish() }
            instrument.waitForIdleSync()
        }
    }

    @Test
    fun firstStartupAndReconnectUseDifferentLabelsAndWaitForEvents() {
        val gate = CompletableDeferred<Unit>()
        onMain {
            prefs.edit().remove("workbench-synced").remove("last-server-overview").commit()
            gateway.eventsGate = gate
            gateway.overviewSample = gateway.overview(System.currentTimeMillis())
            recreateModel()
            assertEquals("首次连接", serverConnectionStatus(model))
            assertEquals(ConnectionStage.Events, model.progress?.stage)
            assertTrue(model.connected)
            assertFalse(model.serverDataConnected)
            assertFalse(model.canRefreshOverview)
            assertFalse(model.overviewLive)
        }
        gate.complete(Unit)
        await { model.overviewLive }
        val restore = CompletableDeferred<Unit>()
        onMain {
            assertEquals(ConnectionKind.First, model.lastConnection?.kind)
            gateway.eventsGate = restore
            recreateModel()
            assertEquals("启动连接", serverConnectionStatus(model))
            assertTrue(model.serverOverview != null)
            assertFalse(model.overviewLive)
        }
        onMain { gateway.overviewSample = gateway.overview(System.currentTimeMillis() + 1) }
        restore.complete(Unit)
        await { model.overviewLive }
        val recover = CompletableDeferred<Unit>()
        onMain {
            assertEquals(ConnectionKind.Startup, model.lastConnection?.kind)
            gateway.eventsGate = recover
            model.defaultNetworkChanged(101)
            model.defaultNetworkChanged(null)
            assertEquals("等待网络", serverConnectionStatus(model))
            assertFalse(model.overviewLive)
            model.defaultNetworkChanged(102)
            assertEquals("重新连接", serverConnectionStatus(model))
            assertFalse(model.overviewLive)
            assertFalse(model.hostOnline)
        }
        onMain { gateway.overviewSample = gateway.overview(System.currentTimeMillis() + 2) }
        recover.complete(Unit)
        await { model.overviewLive && model.progress == null }
        onMain { assertEquals(ConnectionKind.Reconnect, model.lastConnection?.kind) }
    }

    @Test
    fun failedSyncKeepsTheLastSampleHistoricalUntilBothRecover() {
        onMain {
            gateway.overviewSample = gateway.overview(System.currentTimeMillis())
            model.refreshOverviewNow()
        }
        await { model.overviewLive }
        onMain { gateway.businessFailure = GatewayException(503, "fixture") }
        await { model.waitingToRetry }
        val sample = CompletableDeferred<JSONObject>()
        onMain {
            assertEquals("恢复同步", serverConnectionStatus(model))
            assertEquals(ConnectionStage.Sync, model.progress?.stage)
            assertTrue(model.progress!!.retryAt!! > 0L)
            assertFalse(model.overviewLive)
            assertFalse(model.canRefreshOverview)
            assertTrue(model.connected)
            gateway.metrics = sample
            gateway.businessFailure = null
            model.retryNow()
        }
        await { model.serverDataConnected && model.overviewRefreshing }
        onMain { assertFalse(model.overviewLive) }
        sample.complete(gateway.overview(System.currentTimeMillis()))
        await { model.overviewLive }
    }

    @Test
    fun rejectsExpiredFutureAndImpossibleMetricsWithoutLosingGoodCache() {
        val now = System.currentTimeMillis()
        val valid = gateway.overview(now)
        onMain {
            gateway.overviewSample = valid
            model.refreshOverviewNow()
        }
        await { model.overviewLive }
        for (bad in listOf(gateway.overview(now), gateway.overview(now - 1), gateway.overview(now - OVERVIEW_MAX_AGE_MS), gateway.overview(now + 120_000L),
            gateway.overview(now + 1).apply { getJSONObject("memory").put("total", 0) },
            gateway.overview(now + 2).apply { getJSONObject("disk").put("available", -2) },
            gateway.overview(now + 3).apply { getJSONArray("load").put(0, "Infinity") },
            gateway.overview(now + 4).apply { getJSONObject("swap").put("used", "Infinity") })) {
            onMain {
                gateway.overviewSample = bad
                model.refreshOverviewNow()
                assertTrue(model.overviewUnavailable)
                assertTrue(model.hostOnline)
                assertEquals(now, model.serverOverview!!.sampledAt)
                assertFalse(model.overviewLive)
                assertEquals(listOf(now), model.metricHistory.samples.map { it.time })
            }
        }
    }

    @Test
    fun sampleExpiresEvenWhenHomeIsNotVisible() {
        onMain {
            model.tab = WorkbenchPage.Settings
            gateway.overviewSample = gateway.overview(System.currentTimeMillis() - OVERVIEW_MAX_AGE_MS + 2_000L)
            model.refreshOverviewNow()
            assertTrue(model.overviewLive)
        }
        await { !model.overviewLive }
        onMain { assertTrue(model.hostOnline && model.canRefreshOverview) }
    }

    @Test
    fun startupFailureShowsRetryDetailsOnHomeWithoutClaimingCachedServicesAreActive() {
        onMain {
            prefs.edit().putString("last-server-overview", gateway.overview(System.currentTimeMillis()).toString()).commit()
            gateway.available = false
            recreateModel()
        }
        await { model.waitingToRetry && (model.progress?.attempt ?: 0) >= 3 }
        val activity = instrument.startActivitySync(Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        try {
            onMain { activity.setContent { WorkbenchTheme { Workbench(model) } } }
            compose.onNodeWithTag("connectionStage").assertTextEquals("等待重试")
            compose.onNodeWithTag("connectionTiming").assertTextContains("秒后重试", substring = true)
            compose.onNodeWithTag("connectionFailure").assertTextContains("连接 SSH · 连接被拒绝", substring = true)
            if (InstrumentationRegistry.getArguments().getString("review") == "true") captureReviewScreen("connection-retry")
            compose.onNodeWithTag("service-ssh").assertDoesNotExist()
            compose.onNodeWithText("运行指标").assertDoesNotExist()
            onMain {
                gateway.overviewSample = gateway.overview(System.currentTimeMillis())
                gateway.available = true
            }
            compose.onNodeWithTag("retryNow").performClick()
            await { model.overviewLive }
            compose.onNodeWithTag("connectionProgress").assertDoesNotExist()
            compose.onNodeWithTag("service-ssh").assertExists()
        } finally {
            onMain { activity.finish() }
            instrument.waitForIdleSync()
        }
    }

    @Test
    fun homeOpensTheExactApprovalAndTheLatestResultInOneTap() {
        onMain {
            gateway.overviewApprovals = JSONArray().put(gateway.approval("first-approval", "第一项检查"))
                .put(gateway.approval("second-approval", "第二项检查"))
            gateway.hasRecentResult = true
        }
        await { model.continuations.count { it.approvalId != null } == 2 && model.latestResults.size == 1 }
        val activity = instrument.startActivitySync(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        try {
            onMain {
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activity.setContent { WorkbenchTheme { Workbench(model) } }
            }
            compose.onNodeWithTag("home-approval-second-approval").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("focusedApproval").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("第二项检查").assertIsDisplayed()
            compose.onNodeWithText("第一项检查").assertDoesNotExist()
            compose.onNodeWithText("拒绝").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("此请求已处理或已失效").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(listOf("second-approval"), onMain { gateway.decisions.toList() })
            compose.openWorkbenchTab("云端")
            compose.onNodeWithTag("home-approval-second-approval").assertDoesNotExist()
            compose.onNodeWithTag("home-result-$RESULT_THREAD").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("验收结果已就绪").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("conversationTitle").assertTextEquals("最近完成的检查")
        } finally {
            onMain { activity.finish() }
            instrument.waitForIdleSync()
        }
    }

    @Test
    fun historySearchCombinesFiltersAndLoadsTheNextMatchingPage() {
        onMain {
            gateway.historyFixture = true
            model.openProject()
        }
        val activity = instrument.startActivitySync(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        try {
            onMain { activity.setContent { WorkbenchTheme { Workbench(model) } } }
            compose.onNodeWithTag("conversationHistory").performClick()
            compose.waitUntil(10_000) { onMain { model.historyThreads.size == 40 } }
            compose.onNodeWithTag("conversationSearch").performTextReplacement("磁盘 & 50%")
            compose.onNodeWithText("全部项目").performClick()
            compose.onNodeWithText("项目乙").performClick()
            compose.onNodeWithText("全部状态").performClick()
            compose.onNodeWithText("失败").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("旧会话磁盘结果").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("loadMoreConversations").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("更早的磁盘记录").fetchSemanticsNodes().isNotEmpty() }
            onMain {
                assertEquals(HistoryFilter("磁盘 & 50%", OTHER_PROJECT, "failed"), model.historyFilter)
                assertEquals(2, model.historyThreads.size)
                assertTrue(gateway.historyPaths.last().contains("before=match2"))
            }
        } finally {
            onMain { activity.finish() }
            instrument.waitForIdleSync()
        }
    }

    @Test
    fun homeReopensProjectAndExistingConversationDraftsAfterRestartWhileOffline() {
        onMain {
            model.draft = "旧会话未发送"
            model.newThread()
            model.selectProject(OTHER_PROJECT)
            model.draft = "项目乙未发送"
            recreateModel()
        }
        await { model.hostOnline && model.savedDrafts.size == 2 }
        onMain { model.disconnect() }
        val activity = instrument.startActivitySync(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        try {
            onMain { activity.setContent { WorkbenchTheme { Workbench(model) } } }
            compose.onNodeWithTag("draft-new:$OTHER_PROJECT").performScrollTo().performClick()
            compose.onNodeWithTag("messageInput").assertTextContains("项目乙未发送")
            onMain { assertEquals(OTHER_PROJECT, model.projectId); assertEquals(null, model.currentId) }
            compose.openWorkbenchTab("云端")
            compose.onNodeWithTag("draft-$THREAD").performScrollTo().performClick()
            compose.onNodeWithTag("messageInput").assertTextContains("旧会话未发送")
            compose.onNodeWithTag("send").assertIsNotEnabled()
            onMain { assertEquals(THREAD, model.currentId); assertTrue(gateway.posted.isEmpty()) }
        } finally {
            onMain { activity.finish() }
            instrument.waitForIdleSync()
        }
    }

    @Test
    fun restoresIndependentProjectAndConversationDrafts() {
        onMain {
            model.draft = "已选会话的草稿"
            model.newThread()
            model.draft = "默认项目的新会话草稿"
            model.selectProject(OTHER_PROJECT)
            model.draft = "另一个项目的新会话草稿"
            recreateModel()
        }
        await { model.hostOnline }
        onMain {
            assertEquals(OTHER_PROJECT, model.projectId)
            assertEquals("另一个项目的新会话草稿", model.draft)
            model.selectProject("default")
            assertEquals("默认项目的新会话草稿", model.draft)
            model.select(THREAD)
        }
        await { !model.busy && model.currentId == THREAD }
        onMain { assertEquals("已选会话的草稿", model.draft) }
    }

    @Test
    fun explicitDisconnectCancelsRecovery() {
        onMain {
            model.draft = "保持编辑"
            gateway.available = false
        }
        await { model.reconnecting && !model.connected }
        val attempts = onMain {
            model.disconnect()
            gateway.available = true
            model.foreground(false)
            model.foreground(true)
            model.defaultNetworkChanged(100)
            model.defaultNetworkChanged(101)
            gateway.connects
        }
        SystemClock.sleep(2500)
        onMain {
            assertFalse(model.connected)
            assertFalse(model.reconnecting)
            assertEquals(attempts, gateway.connects)
            assertEquals(THREAD, model.currentId)
            assertEquals("保持编辑", model.draft)
            assertTrue(gateway.posted.isEmpty())
        }
    }

    @Test
    fun networkRecoveryReopensTransportWithoutWaitingForTheFailedConnection() {
        val attempts = onMain {
            model.defaultNetworkChanged(100)
            model.draft = "切网时保留草稿"
            model.defaultNetworkChanged(null)
            assertFalse(model.connected)
            assertTrue(model.reconnecting)
            gateway.connects
        }
        SystemClock.sleep(1200)
        onMain {
            assertEquals(attempts, gateway.connects)
            model.defaultNetworkChanged(101)
        }
        await { model.hostOnline && gateway.connects == attempts + 1 }
        onMain {
            assertEquals(THREAD, model.currentId)
            assertEquals("切网时保留草稿", model.draft)
            assertTrue(gateway.posted.isEmpty())
        }
    }

    @Test
    fun keepsTheExistingSshSessionAndEventStreamDuringAShortBackgroundSwitch() {
        val (connects, streams, updates) = onMain {
            model.defaultNetworkChanged(100)
            model.draft = "交接草稿"
            model.foreground(false)
            Triple(gateway.connects, gateway.streams, gateway.updatePaths.size)
        }
        await { gateway.updatePaths.size > updates }
        onMain {
            model.foreground(true)
            assertTrue(model.hostOnline)
            assertFalse(model.reconnecting)
            assertEquals(connects, gateway.connects)
            assertEquals(streams, gateway.streams)
            assertEquals(THREAD, model.currentId)
            assertEquals("交接草稿", model.draft)
        }
    }

    @Test
    fun reconnectsOnceWhenTheNetworkChangesInTheBackground() {
        val connects = onMain {
            model.defaultNetworkChanged(100)
            model.foreground(false)
            model.defaultNetworkChanged(null)
            model.defaultNetworkChanged(101)
            val previous = gateway.connects
            model.foreground(true)
            previous
        }
        await { model.hostOnline && gateway.connects == connects + 1 }
        onMain {
            assertFalse(model.reconnecting)
            assertEquals(THREAD, model.currentId)
        }
    }

    @Test
    fun reopensTheSshSessionWhenItsSocketClosedInTheBackground() {
        val connects = onMain {
            model.foreground(false)
            gateway.latestConnection?.disconnect()
            val previous = gateway.connects
            model.foreground(true)
            previous
        }
        await { model.hostOnline && gateway.connects == connects + 1 }
    }

    @Test
    fun mergesUpdatesAcrossPagesAndLoadsOlderMessages() {
        onMain {
            gateway.pages.add(gateway.update("next", messages = listOf(gateway.message("new", "片段", 20)), more = true))
            gateway.pages.add(gateway.update("done", messages = listOf(gateway.message("new", "全文", 20)),
                historyBefore = "older", reset = true))
        }
        await { model.canLoadOlderMessages && model.messages.singleOrNull()?.optString("text") == "全文" }
        onMain {
            assertTrue(gateway.updatePaths.any { it.endsWith("&cursor=next") })
            model.loadOlderMessages()
        }
        await { model.messages.size == 2 && !model.busy }
        onMain {
            assertEquals(listOf("old", "new"), model.messages.map { it.getString("id") })
            assertEquals("全文", model.messages.last().getString("text"))
            assertFalse(model.canLoadOlderMessages)
        }
    }

    @Test
    fun retriesAnInvalidUpdatesCursorWithoutUsingTheLegacySnapshot() {
        onMain { gateway.rejectCursor = true }
        await { gateway.updatePaths.size >= 3 && gateway.updatePaths.last() == "/v1/threads/$THREAD/updates?limit=40" }
        onMain {
            assertEquals(THREAD, model.currentId)
            assertTrue(model.hostOnline)
        }
    }

    @Test
    fun readsOtherThreadApprovalsFromTheOverview() {
        onMain {
            gateway.overviewApprovals = JSONArray()
                .put(JSONObject().put("id", "current-approval").put("threadId", THREAD))
                .put(JSONObject().put("id", "other-approval").put("threadId", OTHER_THREAD))
        }
        await { model.pendingApprovals.map { it.getString("id") } == listOf("other-approval") }
        onMain {
            assertEquals(THREAD, model.currentId)
            assertTrue(gateway.updatePaths.all { it.startsWith("/v1/threads/$THREAD/updates?") })
            val item = model.continuations.single()
            assertEquals(OTHER_THREAD, item.id)
            assertEquals(OTHER_PROJECT, item.project)
            assertEquals("待审批", item.state)
            model.select(item.id)
        }
        await { !model.busy && model.currentId == OTHER_THREAD }
        onMain {
            assertEquals(OTHER_PROJECT, model.projectId)
            assertEquals(WorkbenchPage.Sessions, model.tab)
            assertEquals("other-approval", model.approvals.single().getString("id"))
        }
    }

    @Test
    fun pendingInstructionSurvivesRestartAndOnlyChecksOriginalReceipt() {
        onMain { gateway.threadStatus = "running" }
        await { model.taskTarget() != null && model.supportsSteer }
        val draft = onMain {
            model.draft = "既有的下一轮草稿"
            Instruction(checkNotNull(model.taskTarget()), "请先汇报进展").also {
                model.submitInstruction(it, false)
            }
        }
        await { model.taskControls.pending != null && !model.busy }
        onMain { gateway.threadStatus = "idle"; recreateModel() }
        await { model.serverDataConnected && model.supportsSteer && model.current != null }
        onMain {
            assertEquals(draft, model.taskControls.pending)
            model.submitInstruction(draft, false)
            model.submitInstruction(draft, true)
        }
        await { model.taskControls.pending == null && !model.busy }
        onMain {
            assertEquals(listOf(false, true), gateway.instructions.map { it.getBoolean("checkOnly") })
            assertTrue(gateway.instructions.all { it.getString("requestId") == draft.requestId })
            assertTrue(gateway.posted.isEmpty())
            assertEquals("既有的下一轮草稿", model.draft)
        }
    }

    @Test
    fun liveControlsKeepDraftAndRequireConfirmationForStop() {
        onMain { gateway.threadStatus = "running"; model.draft = "下一轮交流内容"; model.openProject() }
        await { model.taskTarget() != null && model.supportsSteer }
        withScreen {
            compose.onNodeWithContentDescription("取消任务").performClick()
            compose.onNodeWithText("确认停止").assertIsDisplayed()
            compose.onNodeWithText("返回").performClick()
            compose.onNodeWithText("补充指令").performClick()
            compose.onNodeWithText("语音补充").assertExists()
            compose.onNodeWithText("先汇报进展").performClick()
            compose.onNodeWithTag("instructionText").assertTextContains("先汇报进展")
            if (InstrumentationRegistry.getArguments().getString("review") == "true") captureReviewScreen("instruction")
            compose.onNodeWithText("发送补充").performClick()
            await { model.taskControls.pending != null && !model.busy }
            compose.onNodeWithText("查询回执").performClick()
            await { model.taskControls.pending == null }
            assertEquals("下一轮交流内容", onMain { model.draft })
            assertEquals(2, onMain { gateway.instructions.size })
        }
    }

    @Test
    fun filterFollowReopenAndQuoteWithoutReplacingDraft() {
        onMain {
            gateway.threadStatus = "interrupted"
            gateway.hasRecentResult = true
            model.openProject("任务")
        }
        await { model.current?.optString("status") == "interrupted" && model.latestResults.isNotEmpty() }
        withScreen {
            compose.onNodeWithTag("taskFilter-1").performScrollTo().performClick()
            compose.onNodeWithTag("taskRow-$THREAD").assertExists()
            compose.onNodeWithTag("taskRow-$RESULT_THREAD").assertDoesNotExist()
            compose.onNodeWithTag("taskFilter-0").performClick()
            compose.onNodeWithTag("follow-$RESULT_THREAD").performScrollTo().performClick()
            compose.onNodeWithTag("taskFilter-2").performScrollTo().performClick()
            compose.onNodeWithTag("taskRow-$THREAD").assertDoesNotExist()
            compose.onNodeWithContentDescription("搜索任务").performScrollTo().performClick()
            compose.onNodeWithTag("taskQuery").performTextInput("不存在的标题")
            compose.onNodeWithText("未找到匹配的任务").assertExists()
            compose.onNodeWithContentDescription("关闭任务搜索").performScrollTo().performClick()
            compose.onNodeWithTag("taskRow-$RESULT_THREAD").performScrollTo().performClick()
            await { model.currentId == RESULT_THREAD }
            onMain { model.draft = "原有草稿" }
            compose.onNodeWithText("引用追问").performClick()
            assertTrue(onMain { model.draft.startsWith("原有草稿\n> 验收结果已就绪") })
            assertTrue(gateway.posted.isEmpty())
            onMain { recreateModel() }
            assertTrue(onMain { RESULT_THREAD in model.taskControls.followed })
        }
    }

    @Test
    fun formattedReplyKeepsOriginalAndImagePreviewLinks() {
        val sample = """
            ## 今日任务进展
            **已完成** 2 项，剩余 1 项待确认。
            - [x] 检查生产网关连接
            - [ ] 核对发布清单
            > 暂停队列不会中断正在执行的任务。
            | 任务 | 优先级 | 状态 |
            | --- | --- | --- |
            | 服务检查 | 高 | 已完成 |
            | 核对清单 | 普通 | 等待中 |
            ```kotlin
            val pending = tasks.filter { it.waiting }
            ```
            [查看图片](sandbox:/tmp/sample.png)
        """.trimIndent()
        val parts = replyParts(sample)
        assertEquals(3, parts.filterIsInstance<ReplyPart.Table>().single().rows.size)
        assertEquals("kotlin", parts.filterIsInstance<ReplyPart.Code>().single().language)
        assertEquals(1, richLine("[查看图片](sandbox:/tmp/sample.png)", "m") { }.getLinkAnnotations(0, 4).size)
        assertTrue(replyParts("```\n# 原始").single() is ReplyPart.Lines)
        onMain { gateway.resultText = sample; model.select(RESULT_THREAD) }
        await { model.currentId == RESULT_THREAD && !model.busy }
        withScreen {
            compose.onNodeWithTag("replyTable").assertExists()
            compose.onNodeWithText("今日任务进展").assertExists()
            compose.onNodeWithText("复制代码").assertExists()
            compose.onNodeWithText("朗读").assertExists()
            if (InstrumentationRegistry.getArguments().getString("review") == "true") {
                SystemClock.sleep(500)
                captureReviewScreen("rich-reply")
            }
            compose.onNodeWithText("原文").performClick()
            compose.onNodeWithText(sample).assertExists()
            compose.onNodeWithText("排版").performClick()
            compose.onNodeWithTag("replyTable").assertExists()
        }
    }

    private fun withScreen(block: () -> Unit) {
        val activity = instrument.startActivitySync(Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        try {
            onMain {
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activity.setContent { WorkbenchTheme { Workbench(model) } }
            }
            block()
        } finally {
            onMain { activity.finish() }
            instrument.waitForIdleSync()
        }
    }

    private fun recreateModel() {
        model.foreground(false)
        models.clear()
        model = WorkbenchModel(app, gateway::newConnection, Credentials("fixture"), prefs)
        models.put("workbench", model)
        model.foreground(true)
    }

    private fun await(condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 20000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (onMain(condition)) return
            SystemClock.sleep(50)
        }
        assertTrue("Expected state was not reached before the deadline", onMain(condition))
    }

    private fun <T> onMain(block: () -> T): T {
        var outcome: Result<T>? = null
        instrument.runOnMainSync { outcome = runCatching(block) }
        return checkNotNull(outcome).getOrThrow()
    }

    private class GatewayFixture {
        var available = true
        var connects = 0
        var streams = 0
        var latestConnection: WorkbenchConnection? = null
        var dropNextResponse = false
        var dropNextBeforeReceipt = false
        var hideReceiptMessages = false
        var uncertain = false
        var threadStatus = "idle"
        var resultText = "验收结果已就绪"
        val instructions = mutableListOf<JSONObject>()
        var uploads = 0
        val posted = mutableListOf<String>()
        val updatePaths = mutableListOf<String>()
        val pages = ArrayDeque<JSONObject>()
        var rejectCursor = false
        var overviewApprovals = JSONArray()
        var businessFailure: Exception? = null
        var eventsGate: CompletableDeferred<Unit>? = null
        var metrics: CompletableDeferred<JSONObject>? = null
        var metricsRequests = 0
        var manualMetricsRequests = 0
        var overviewSample: JSONObject? = null
        var hasRecentResult = false
        var historyFixture = false
        val historyPaths = mutableListOf<String>()
        val decisions = mutableListOf<String>()
        private val received = linkedMapOf<String, String>()

        fun newConnection(): WorkbenchConnection = object : WorkbenchConnection {
            override var connected = false
                private set

            override suspend fun connect(c: Credentials) {
                connects++
                if (!available) throw java.net.ConnectException("Connection refused")
                connected = true
            }

            override fun disconnect() { connected = false }

            override fun changes() = super<WorkbenchConnection>.changes().onStart { streams++; eventsGate?.await() }

            override suspend fun request(path: String, body: JSONObject?, delete: Boolean): JSONObject {
                if (!available || !connected) throw IOException("模拟网络中断")
                if (path == "/v1/threads") businessFailure?.let { throw it }
                if (historyFixture && path.startsWith("/v1/threads?limit=")) {
                    historyPaths += path
                    val uri = Uri.parse("https://fixture$path")
                    val query = uri.getQueryParameter("q")
                    val project = uri.getQueryParameter("projectId")
                    val status = uri.getQueryParameter("status")
                    val before = uri.getQueryParameter("before")
                    val match = query == "磁盘 & 50%" && project == OTHER_PROJECT && status == "failed"
                    val rows = when {
                        match -> listOf(JSONObject().put("id", if (before == null) "old-result" else "older-result")
                            .put("title", if (before == null) "旧会话磁盘结果" else "更早的磁盘记录")
                            .put("projectId", OTHER_PROJECT).put("status", "failed").put("updated", 20))
                        query == null && project == null && status == null -> (1..40).map {
                            thread().put("id", "history-$it").put("title", "会话 $it").put("updated", 50 + it)
                        }
                        else -> emptyList()
                    }
                    return JSONObject().put("threads", JSONArray(rows)).put("searchSupported", true)
                        .put("hasMore", match && before == null).put("nextBefore", "match2")
                }
                if (path.startsWith("/v1/threads/") && "/updates?" in path) updatePaths.add(path)
                if (path.startsWith("/v1/threads/$THREAD/updates?")) {
                    if (rejectCursor && "&cursor=" in path) {
                        rejectCursor = false
                        throw GatewayException(400, "分页参数无效")
                    }
                    val response = pages.removeFirstOrNull() ?: if (path.endsWith("&cursor=done")) update("done", emptyList())
                        else snapshot().put("cursor", "fixture-cursor").put("hasMore", false)
                            .put("reset", "&cursor=" !in path || threadStatus == "interrupted")
                    path.substringAfter("&requestId=", "").takeIf { it.isNotEmpty() }?.let { id ->
                        response.put("receipt", JSONObject().put("requestId", id).put("state",
                            if (uncertain) "unknown" else if (id in received) "accepted" else "missing"))
                    }
                    return response
                }
                if (path.startsWith("/v1/threads/$OTHER_THREAD/updates?")) {
                    val approvals = overviewApprovals.objects().filter { it.optString("threadId") == OTHER_THREAD }
                    return JSONObject().put("thread", otherThread()).put("cursor", "other-fixture-cursor")
                        .put("hasMore", false).put("reset", true).put("messages", JSONArray()).put("approvals", JSONArray(approvals))
                }
                if (path.startsWith("/v1/threads/$RESULT_THREAD/updates?")) {
                    return update("result-cursor", listOf(message("latest-result", resultText, 50).put("status", "completed")), reset = true)
                        .put("thread", resultThread())
                }
                if (path.startsWith("/v1/approvals/")) {
                    val id = path.substringAfterLast('/')
                    decisions.add(id)
                    overviewApprovals = JSONArray(overviewApprovals.objects().filterNot { it.getString("id") == id })
                    return JSONObject().put("thread", otherThread()).put("messages", JSONArray())
                        .put("approvals", overviewApprovals)
                }
                return when (path) {
                    "/v1/status", "/v1/status?refresh=1" -> {
                        metricsRequests++
                        if (path.endsWith("?refresh=1")) manualMetricsRequests++
                        metrics?.await() ?: overviewSample ?: JSONObject()
                    }
                    "/v1/projects" -> JSONObject().put("projects", JSONArray().put(JSONObject().put("id", "default"))
                        .put(JSONObject().put("id", OTHER_PROJECT).put("name", "项目乙")))
                    "/v1/threads" -> JSONObject().put("threads", JSONArray().put(thread()).apply {
                        if (overviewApprovals.length() > 0) put(otherThread())
                        if (hasRecentResult) put(resultThread())
                    })
                        .put("supportsSteer", true)
                        .put("projectsWithEmptyThreads", JSONArray())
                        .put("approvals", overviewApprovals)
                        .put("recentResults", if (hasRecentResult) JSONArray().put(resultThread()) else JSONArray())
                    "/v1/threads?limit=40" -> JSONObject().put("threads", JSONArray().put(thread())).put("hasMore", false)
                    "/v1/threads/$THREAD/history?limit=40&before=older" -> JSONObject()
                        .put("messages", JSONArray(listOf(message("old", "更早", 10), message("new", "旧内容", 20))))
                        .put("hasMore", false)
                    "/v1/attachments" -> {
                        assertEquals(THREAD, body?.getString("threadId"))
                        assertEquals("image/png", body?.getString("mime"))
                        JSONObject().put("id", "attachment-${++uploads}")
                    }
                    "/v1/threads/$THREAD/steer" -> {
                        val instruction = checkNotNull(body)
                        assertEquals("turn-1", instruction.getString("expectedTurnId"))
                        instructions.add(instruction)
                        JSONObject().put("requestId", instruction.getString("requestId")).put("turnId", "turn-1")
                            .put("state", if (instruction.getBoolean("checkOnly")) "accepted" else "unknown")
                    }
                    "/v1/threads/$THREAD/messages" -> {
                        val submission = checkNotNull(body)
                        val id = submission.getString("requestId")
                        if (uploads != 0) assertEquals("attachment-1", submission.getJSONArray("attachmentIds").getString(0))
                        posted.add(id)
                        if (dropNextBeforeReceipt) {
                            dropNextBeforeReceipt = false
                            available = false
                            throw IOException("写入前断网")
                        }
                        received[id] = submission.getString("text")
                        if (dropNextResponse) {
                            dropNextResponse = false
                            available = false
                            throw IOException("写入后回执丢失")
                        }
                        snapshot().put("receipt", JSONObject().put("requestId", id).put("state", "accepted"))
                    }
                    else -> error("Unexpected API path $path")
                }
            }

        }.also { latestConnection = it }

        private fun thread() = JSONObject().put("id", THREAD).put("status", threadStatus).put("projectId", "default")
            .put("turnId", if (threadStatus == "running") "turn-1" else JSONObject.NULL)
        private fun otherThread() = JSONObject().put("id", OTHER_THREAD).put("status", "approval").put("projectId", OTHER_PROJECT)
        private fun resultThread() = JSONObject().put("id", RESULT_THREAD).put("title", "最近完成的检查")
            .put("status", "idle").put("projectId", "default").put("updated", 50)
        fun approval(id: String, reason: String) = JSONObject().put("id", id).put("threadId", OTHER_THREAD)
            .put("method", "item/commandExecution/requestApproval")
            .put("params", JSONObject().put("reason", reason).put("command", "printf audit"))
        fun overview(timestamp: Long): JSONObject {
            fun service(name: String, state: String) = JSONObject().put("name", name).put("state", state)
            return JSONObject().put("timestamp", timestamp).put("cpus", 2).put("uptime", 3600L)
                .put("load", JSONArray(listOf(0.15)))
                .put("memory", JSONObject().put("used", 20).put("total", 80))
                .put("swap", JSONObject().put("used", 0))
                .put("disk", JSONObject().put("total", 100).put("available", 80))
                .put("services", JSONArray(listOf(service("ssh", "active"), service("chrony", "inactive"), service("tuned", "failed"))))
                .put("incidents", JSONArray().put(service("tuned", "failed").put("observedAt", timestamp - 2_000L)))
        }
        fun message(id: String, text: String, created: Long) = JSONObject().put("id", id).put("role", "assistant")
            .put("text", text).put("created", created)
        fun update(cursor: String, messages: List<JSONObject>, more: Boolean = false, historyBefore: String? = null,
            reset: Boolean = false) = JSONObject().put("thread", thread()).put("approvals", JSONArray())
            .put("messages", JSONArray(messages)).put("cursor", cursor).put("reset", reset).put("hasMore", more)
            .put("historyBefore", historyBefore ?: JSONObject.NULL)

        private fun snapshot() = JSONObject().put("thread", thread())
            .put("messages", JSONArray(received.filter { !hideReceiptMessages }.map { (id, text) ->
                JSONObject().put("id", "u-$id").put("role", "user").put("text", text)
            })).put("approvals", JSONArray())
    }

    private companion object {
        const val THREAD = "reconnect-test-thread"
        const val OTHER_THREAD = "reconnect-test-other-thread"
        const val RESULT_THREAD = "reconnect-test-result-thread"
        const val OTHER_PROJECT = "fixture-project"
    }
}
