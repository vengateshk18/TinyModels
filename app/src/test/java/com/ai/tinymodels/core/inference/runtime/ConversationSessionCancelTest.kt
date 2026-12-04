package com.ai.tinymodels.core.inference.runtime

import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.NoRepeatNgramConfig
import com.google.ai.edge.litertlm.RepetitionPenaltyConfig
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SuppressTokensConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * Leaving a screen mid-generation cancels the collector. The native decode
 * must be told to stop too, otherwise closing the conversation frees memory
 * the decoder is still using (a native crash, not a Kotlin exception).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ConversationSessionCancelTest {

    private fun hangingConversation(): Conversation {
        val conversation = mockk<Conversation>(relaxed = true)
        every {
            conversation.sendMessageAsync(
                any<String>(),
                any<Map<String, Any>>(),
                any<RepetitionPenaltyConfig>(),
                any<NoRepeatNgramConfig>(),
                any<SuppressTokensConfig>(),
                any<Int>(),
                any<ThinkingConfig>(),
                any<ResponseFormat>()
            )
        } returns flow<Message> { awaitCancellation() }
        return conversation
    }

    @Test
    fun `cancelling the collector cancels the native decode`() = runTest {
        val conversation = hangingConversation()
        val session = ConversationSession(conversation, maxContextTokens = 1000)

        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            (session.send("hi", emptyList()) as Flow<*>).collect { }
        }
        job.cancel()
        job.join()

        verify(exactly = 1) { conversation.cancelProcess() }
    }

    @Test
    fun `close cancels the native decode before closing the conversation`() {
        val conversation = mockk<Conversation>(relaxed = true)
        ConversationSession(conversation, maxContextTokens = 1000).close()

        verifyOrder {
            conversation.cancelProcess()
            conversation.close()
        }
    }
}
