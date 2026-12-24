package com.ai.tinymodels.core.inference.runtime

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A room retains its own transcript while App Server owns the engine. The
 * native conversation exists only for a turn under the shared engine lock.
 */
internal class SharedModelChatSession(
    private val request: SessionRequest,
    override val inputBudget: SessionInputBudget,
    private val withNativeSession: suspend (SessionRequest, suspend (ChatSession) -> Unit) -> Unit
) : ChatSession {
    private val closed = AtomicBoolean(false)
    private var history = trim(request.history, request.pendingInputTokens)

    override var estimatedTokensInContext: Int = inputBudget.fixedTokens + history.sumOf(::cost)
        private set

    override val isContextNearFull: Boolean
        get() = estimatedTokensInContext >= inputBudget.windowTokens * 0.8

    override fun send(text: String, imagePaths: List<String>): Flow<ChatStreamChunk> = flow {
        check(!closed.get()) { "Conversation is closed" }
        val current = ChatTurn(ChatTurn.Role.USER, text, imagePaths)
        val incoming = cost(current)
        if (!inputBudget.fits(incoming)) throw ContextBudgetExceededException()
        val retained = trim(history, incoming)
        var latest = ChatStreamChunk.EMPTY
        withNativeSession(request.copy(history = retained, pendingInputTokens = incoming)) { native ->
            check(!closed.get()) { "Conversation is closed" }
            native.send(text, imagePaths).collect { chunk ->
                latest = chunk
                emit(chunk)
            }
            estimatedTokensInContext = native.estimatedTokensInContext
        }
        if (latest.answer.isNotBlank()) {
            history = retained + current + ChatTurn(ChatTurn.Role.ASSISTANT, latest.answer)
        }
    }

    // Chat rebuilds from its saved messages and trims the overflow while sharing.
    override suspend fun summarizeOlderTurns(older: List<ChatTurn>): String? = null

    override fun close() {
        closed.set(true)
    }

    private fun trim(turns: List<ChatTurn>, pendingTokens: Int) =
        SessionBudget.historyForSession(
            turns, inputBudget.windowTokens, inputBudget.fixedTokens, pendingTokens, inputBudget.outputTokens
        )

    private fun cost(turn: ChatTurn) = SessionBudget.promptTokens(turn.text, turn.imagePaths.size)
}
