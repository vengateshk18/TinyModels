package com.ai.tinymodels.domain.repository

import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** Shared hard ceiling for the invisible first scan, not for explicit browsing. */
internal class CollectionPrefillBudget(private val limit: Int = 40) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<CollectionPrefillBudget>

    private val remaining = AtomicInteger(limit)
    val exhausted: Boolean get() = remaining.get() <= 0

    fun claimRequest() {
        if (remaining.getAndUpdate { if (it > 0) it - 1 else 0 } <= 0) throw LimitReached()
    }

    class LimitReached : IOException("Automatic collection scan reached its request limit")
}
