package com.ai.tinymodels.core.inference.runtime

import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** One notification per turn, only at the backend boundary, with no prompt content. */
internal class PromptDispatchObserver(
    private val onDispatch: () -> Unit
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<PromptDispatchObserver>

    private val notified = AtomicBoolean(false)
    fun dispatch() {
        if (notified.compareAndSet(false, true)) onDispatch()
    }
}

internal suspend fun observePromptDispatch() {
    val context = currentCoroutineContext()
    context.ensureActive()
    context[PromptDispatchObserver]?.dispatch()
}
