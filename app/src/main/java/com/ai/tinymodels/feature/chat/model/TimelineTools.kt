package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.core.inference.tools.ChatTool
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Shows each on-device tool call as its own step in the reply timeline. Only the tool's
 * name is kept, never what it was asked or what it answered. Web tools already report
 * through [TimelineSearch].
 */
internal class TimelineTools(private val state: MutableStateFlow<ChatUiState>) {
    fun wrap(tool: ChatTool): ChatTool {
        if (tool.spec.name in WEB_TOOLS) return tool
        return object : ChatTool {
            override val spec = tool.spec

            override suspend fun run(arguments: Map<String, String>): String {
                val step = ReplyStep(ReplyPhase.USING_TOOL, System.nanoTime(), toolName = spec.name)
                state.update { current ->
                    val timeline = current.replyTimeline ?: return@update current
                    if (timeline.activePhase == null) current else current.copy(replyTimeline = timeline.advance(step))
                }
                var cancelled = false
                try {
                    return tool.run(arguments)
                } catch (failure: CancellationException) {
                    cancelled = true
                    throw failure
                } finally {
                    if (!cancelled && currentCoroutineContext().isActive) {
                        val waiting = ReplyStep(
                            ReplyPhase.PREPARING, System.nanoTime(), preparation = ReplyPreparation.RESUMING
                        )
                        state.update { current ->
                            val timeline = current.replyTimeline ?: return@update current
                            // A late call must not touch another attempt or another chat.
                            if (timeline.steps.lastOrNull() !== step) current
                            else current.copy(replyTimeline = timeline.advance(waiting, step))
                        }
                    }
                }
            }
        }
    }

    private companion object {
        private val WEB_TOOLS = setOf("web_search", "open_page")
    }
}
