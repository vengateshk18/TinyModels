package com.ai.tinymodels.feature.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.chat.components.JumpToLatestButton
import com.ai.tinymodels.feature.chat.components.MessageBubble
import com.ai.tinymodels.feature.chat.model.UiChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ChatNavigationAccessibilityTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun copyAndRegenerateProvideDistinctFullSizeActionsAtLargeText() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                MaterialTheme {
                    Box(Modifier.width(320.dp)) {
                        MessageBubble(
                            message = UiChatMessage("reply", false, "A reply.", timestamp = 1L),
                            onSpeak = {},
                            onRegenerate = {}
                        )
                    }
                }
            }
        }
        val copy = compose.onNodeWithContentDescription(text(R.string.chat_message_copy_content_description))
            .assertHasClickAction().getUnclippedBoundsInRoot()
        val regenerate = compose.onNodeWithContentDescription(text(R.string.chat_message_regenerate_content_description))
            .assertHasClickAction().getUnclippedBoundsInRoot()
        for (bounds in listOf(copy, regenerate)) {
            assertTrue(bounds.right - bounds.left >= 48.dp)
            assertTrue(bounds.bottom - bounds.top >= 48.dp)
        }
        assertTrue(
            copy.right <= regenerate.left || regenerate.right <= copy.left ||
                copy.bottom <= regenerate.top || regenerate.bottom <= copy.top
        )
    }

    @Test
    fun jumpToLatestExposesReplyStateAndSupportsAnAccessibleClick() {
        var taps = 0
        val writing = mutableStateOf(true)
        compose.setContent {
            MaterialTheme { JumpToLatestButton(isWriting = writing.value, onClick = { taps++ }) }
        }
        val jump = compose.onNodeWithText(text(R.string.chat_room_jump_to_latest))
        jump.assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.chat_room_jump_writing)))
            .performClick()
        compose.runOnIdle {
            assertEquals(1, taps)
            writing.value = false
        }
        jump.assertHasClickAction()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }

    private fun text(resource: Int): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(resource)
}
