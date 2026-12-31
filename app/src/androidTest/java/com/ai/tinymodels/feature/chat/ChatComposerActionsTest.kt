package com.ai.tinymodels.feature.chat

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.ai.tinymodels.feature.chat.model.ReturnedDraft
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.chat.components.ChatInputBar
import com.ai.tinymodels.feature.chat.model.GenerationState
import com.ai.tinymodels.feature.chat.model.ModelChipState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ChatComposerActionsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun blankComposerExposesVoiceAndTypingReplacesItWithSend() {
        var voiceOpens = 0
        var pickerOpens = 0
        var sent: String? = null
        val draft = mutableStateOf(TextFieldValue())
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(300.dp)) {
                    ChatInputBar(
                        generation = GenerationState.IDLE,
                        canSend = true,
                        onSend = { message, _ -> sent = message },
                        onStop = {},
                        model = ModelChipState.Ready("example/Gemma", "CPU"),
                        onChooseModel = { pickerOpens++ },
                        onOpenVoiceMode = { voiceOpens++ },
                        draft = draft
                    )
                }
            }
        }

        with(compose) {
            onNodeWithContentDescription(text(R.string.chat_options_content_description)).assertHasClickAction()
            onNodeWithContentDescription(text(R.string.chat_room_dictation_start)).assertHasClickAction()
            onNodeWithContentDescription(text(R.string.chat_model_choose_content_description), substring = true)
                .assertHasClickAction().performClick()
            onNodeWithContentDescription(text(R.string.voice_mode_open)).assertHasClickAction().performClick()
            onNodeWithContentDescription(text(R.string.chat_send_content_description)).assertDoesNotExist()
            onNode(hasSetTextAction()).performTextInput("Try offline AI")
            onNodeWithContentDescription(text(R.string.voice_mode_open)).assertDoesNotExist()
            onNodeWithContentDescription(text(R.string.chat_send_content_description))
                .assertHasClickAction().performClick()
            runOnIdle {
                assertEquals(1, voiceOpens)
                assertEquals(1, pickerOpens)
                assertEquals("Try offline AI", sent)
            }
        }
    }

    @Test fun rejectedContextKeepsTheDraftAndDoesNotSend() {
        val draft = mutableStateOf(TextFieldValue("Edit this long message"))
        var sent = 0
        compose.setContent {
            MaterialTheme {
                ChatInputBar(
                    generation = GenerationState.IDLE,
                    canSend = true,
                    onSend = { _, _ -> sent++ },
                    onStop = {},
                    validateContext = { _, _ -> false },
                    draft = draft
                )
            }
        }

        compose.onNodeWithContentDescription(text(R.string.chat_send_content_description)).performClick()
        compose.runOnIdle {
            assertEquals("Edit this long message", draft.value.text)
            assertEquals(0, sent)
        }
    }

    @Test fun aSentPromptLeavesTheMessageBoxAndComesBackIfItCannotBeSaved() {
        val draft = mutableStateOf(TextFieldValue("Original draft"))
        var taken by mutableStateOf(false)
        var returned by mutableStateOf<ReturnedDraft?>(null)
        compose.setContent {
            MaterialTheme {
                ChatInputBar(
                    generation = GenerationState.IDLE,
                    canSend = true,
                    onSend = { _, _ -> error("Use onSubmit") },
                    onStop = {},
                    onSubmit = { _, _ -> taken },
                    returnedDraft = returned,
                    onDraftReturned = { returned = null },
                    draft = draft
                )
            }
        }
        val send = compose.onNodeWithContentDescription(text(R.string.chat_send_content_description))
        send.performClick()
        compose.runOnIdle {
            assertEquals("Original draft", draft.value.text)
            taken = true
        }
        send.performClick()
        compose.runOnIdle {
            assertEquals("", draft.value.text)
            draft.value = TextFieldValue("Next one")
            returned = ReturnedDraft("Original draft", null)
        }
        compose.runOnIdle {
            assertEquals("Original draft\nNext one", draft.value.text)
            assertEquals(null, returned)
        }
    }

    private fun text(id: Int): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
}
