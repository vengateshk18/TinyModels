package com.ai.tinymodels.feature.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.chat.components.ChatRoomHeader
import com.ai.tinymodels.feature.chat.model.ChatListItem
import com.ai.tinymodels.feature.chat.model.ChatUiState
import com.ai.tinymodels.feature.chat.model.ContextUsage
import com.ai.tinymodels.feature.chat.model.GenerationState
import com.ai.tinymodels.feature.chat.model.ModelChipState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ChatToolbarActionsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun bothButtonsHaveMatchingTouchTargetsAndDistinctActions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var opened = ""
        val generation = mutableStateOf(GenerationState.IDLE)
        compose.setContent {
            MaterialTheme {
                ChatRoomHeader(
                    state = ChatUiState(
                        model = ModelChipState.Ready("Gemma", "CPU"),
                        contextUsage = ContextUsage(usedTokens = 700, maxTokens = 1_000),
                        generation = generation.value
                    ),
                    searching = false,
                    onBack = {},
                    onInsights = { opened = "context" },
                    onSettings = { opened = "inference" }
                )
            }
        }
        val insights = compose.onNodeWithContentDescription(context.getString(R.string.chat_room_context_usage_title))
        val settings = compose.onNodeWithContentDescription(context.getString(R.string.chat_room_session_settings_content_description))
        insights.assert(SemanticsMatcher.expectValue(
            SemanticsProperties.StateDescription, context.getString(R.string.common_percent, 70)
        ))
        val first = insights.getUnclippedBoundsInRoot()
        val second = settings.getUnclippedBoundsInRoot()
        assertEquals(first.right - first.left, second.right - second.left)
        assertTrue(first.right - first.left >= 48.dp)
        assertTrue(first.bottom - first.top >= 48.dp)
        insights.performClick()
        compose.runOnIdle { assertEquals("context", opened) }
        settings.performClick()
        compose.runOnIdle {
            assertEquals("inference", opened)
            generation.value = GenerationState.GENERATING
        }
        settings.assertIsNotEnabled()
        insights.assertIsEnabled()
    }
    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun toolbarMatchesChatsHistoryWithLongTitleAndChangingStatus() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val searching = mutableStateOf(false)
        var opened = 0
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                MaterialTheme {
                    Column {
                        TopAppBar(
                            title = { Text(context.getString(R.string.chat_tab_title)) },
                            modifier = Modifier.testTag("historyToolbar"), windowInsets = WindowInsets(0)
                        )
                        ChatRoomHeader(
                            state = ChatUiState(
                                model = ModelChipState.Ready("Gemma", "CPU"),
                                activeChatId = "chat",
                                chats = listOf(ChatListItem("chat", "A very long title that may not fit at a large text size", null, 1L))
                            ),
                            searching = searching.value, onBack = {}, onInsights = {}, onSettings = {},
                            onActivity = { opened++ }, modifier = Modifier.testTag("toolbar"),
                            contentInsets = WindowInsets(0)
                        )
                    }
                }
            }
        }
        fun height(tag: String) = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertEquals(height("historyToolbar"), height("toolbar"))
        compose.onNode(SemanticsMatcher.expectValue(
            SemanticsProperties.StateDescription, context.getString(R.string.insights_ready)
        )).assertHasClickAction().performClick()
        compose.runOnIdle {
            assertEquals(1, opened)
            searching.value = true
        }
        assertEquals(height("historyToolbar"), height("toolbar"))
        compose.onNode(SemanticsMatcher.expectValue(
            SemanticsProperties.StateDescription, context.getString(R.string.insights_searching)
        )).assertHasClickAction()
    }
}
