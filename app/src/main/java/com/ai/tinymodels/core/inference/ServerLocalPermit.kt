package com.ai.tinymodels.core.inference

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** Capability valid only in the dynamic scope of a local turn admitted by its sharing session. */
internal class ServerLocalPermit(val owner: Any) : AbstractCoroutineContextElement(Key) {
    @Volatile var valid = true
        private set
    fun expire() { valid = false }
    companion object Key : CoroutineContext.Key<ServerLocalPermit>
}
