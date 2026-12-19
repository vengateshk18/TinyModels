package com.ai.tinymodels.feature.chat

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.chat.components.ChatActivityContent
import com.ai.tinymodels.feature.chat.model.ReplyInputs
import com.ai.tinymodels.feature.chat.model.ReplyOutcome
import com.ai.tinymodels.feature.chat.model.ReplyPhase
import com.ai.tinymodels.feature.chat.model.ReplyStep
import com.ai.tinymodels.feature.chat.model.ReplyTimeline
import org.junit.Rule
import org.junit.Test

class ChatTimelineInputsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun onlyRecordedInputsAreShownAndAvailableToolsAreNotReportedAsCalls() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val timeline = mutableStateOf(ReplyTimeline(0L, listOf(ReplyStep(ReplyPhase.RESPONDING, 0L, 32L)), ReplyOutcome.COMPLETE))
        compose.setContent { MaterialTheme { ChatActivityContent(timeline.value, 32_000_000L) {} } }
        val heading = compose.onNodeWithText(context.getString(R.string.chat_activity_inputs_title))
        heading.assertDoesNotExist()
        compose.runOnIdle { timeline.value = timeline.value.copy(inputs = ReplyInputs()) }
        heading.assertDoesNotExist()
        compose.runOnIdle {
            timeline.value = timeline.value.copy(inputs = ReplyInputs(
                skills = listOf("My study guide"), availableTools = listOf("calculator"), photoCount = 2,
            ))
        }
        heading.assertExists()
        compose.onNodeWithText("My study guide").assertExists()
        compose.onNodeWithText("calculator").assertExists()
        compose.onNodeWithText(context.getString(R.string.chat_activity_inputs_photos, 2)).assertExists()
        compose.onNodeWithText(context.getString(R.string.chat_activity_inputs_summary)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.chat_activity_tool, "calculator")).assertDoesNotExist()
    }
}
