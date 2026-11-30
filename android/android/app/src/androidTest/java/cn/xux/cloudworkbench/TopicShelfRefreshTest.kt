package cn.xux.cloudworkbench

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TopicShelfRefreshTest {
    @get:Rule val compose = createComposeRule()

    @Test fun replacingEditionWhileAtTheEndUsesConsistentPageKeys() {
        val topics = (1..9).map {
            JSONObject().put("url", "https://example.org/$it").put("category", "科技").put("headline", "话题 $it")
        }
        val edition = mutableStateOf(topics.take(3))
        compose.setContent {
            WorkbenchTheme {
                TopicShelf(rememberSearchBackdrop(), edition.value, "ready", 1L, true, false, Modifier.fillMaxWidth()) {}
            }
        }
        fun goTo(index: Int) {
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(index)
            compose.onNodeWithText("话题 ${index + 1}").assertIsDisplayed()
        }
        goTo(2)
        compose.runOnIdle { edition.value = topics }
        goTo(8)
        compose.runOnIdle { edition.value = topics.take(3) }
        goTo(2)
    }
}
