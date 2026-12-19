package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.domain.model.SamplerSettings
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.Message
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationSessionCompactionTest {
    private val engine = mockk<Engine>()
    private val live = mockk<Conversation>(relaxed = true)
    private val prompts = mutableListOf<String>()
    private val configs = mutableListOf<ConversationConfig>()
    private val temporary = mutableListOf<Conversation>()
    private var summarize: (String) -> Message = { Message.model("The digest.") }

    private fun session(window: Int = 2048): ConversationSession {
        every { engine.createConversation(capture(configs)) } answers {
            if (configs.size == 1) live else mockk<Conversation>(relaxed = true).also { scratch ->
                temporary.add(scratch)
                every {
                    scratch.sendMessage(
                        capture(prompts), any(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull()
                    )
                } answers { summarize(firstArg()) }
            }
        }
        return ConversationSession.create(
            engine = engine, systemInstruction = "User's custom system settings",
            history = listOf(ChatTurn(ChatTurn.Role.USER, "Existing conversation")),
            sampler = SamplerSettings(), maxContextTokens = window
        )
    }

    @Test
    fun `compaction closes live KV and summarizes in one clean temporary conversation`() = runTest {
        val session = session()
        val older = listOf(ChatTurn(ChatTurn.Role.USER, "Remember this specific request."))

        assertEquals("The digest.", session.summarizeOlderTurns(older))
        session.close() // ChatViewModel may close this reference again while rebuilding.

        val config = configs.drop(1).single()
        assertTrue(config.initialMessages.isEmpty())
        assertNull(config.systemInstruction)
        assertTrue(config.tools.isEmpty())
        assertFalse(config.automaticToolCalling)
        assertEquals(SessionBudget.digestTokenBudget(2048), config.maxOutputToken)
        assertTrue(prompts.single().contains("Remember this specific request."))
        val scratch = temporary.single()
        verify(exactly = 1) { live.close() }
        verifyOrder {
            live.close()
            engine.createConversation(config)
            scratch.sendMessage(any<String>(), any(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull())
            scratch.close()
        }
    }

    @Test
    fun `large older prefix is passed through bounded chunks not silently discarded`() = runTest {
        val session = session(window = 1024)
        val older = listOf(ChatTurn(ChatTurn.Role.USER, "START " + "あ🍃".repeat(125) + " FINISH"))

        assertEquals("The digest.", session.summarizeOlderTurns(older))

        assertTrue(prompts.size > 1)
        assertTrue(prompts.first().contains("START"))
        assertTrue(prompts.last().contains("FINISH"))
        assertTrue(prompts.drop(1).all { it.contains("The digest.") })
        assertTrue(prompts.all { it.toByteArray().size + 128 < 1024 })
        assertTrue(prompts.none { it.contains("\ufffd") })
        assertEquals(temporary.size, prompts.size)
        temporary.forEach { scratch -> verify(exactly = 1) { scratch.close() } }
    }

    @Test
    fun `cancellation closes scratch and is not swallowed as a failed digest`() = runTest {
        val session = session()
        summarize = { throw CancellationException("Cancelled test decode") }

        var cancelled = false
        try {
            session.summarizeOlderTurns(listOf(ChatTurn(ChatTurn.Role.USER, "Remember this.")))
        } catch (e: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        val scratch = temporary.single()
        verify(exactly = 1) { scratch.close() }
        verify(exactly = 0) { scratch.cancelProcess() } // Synchronous send already returned.
    }
}
