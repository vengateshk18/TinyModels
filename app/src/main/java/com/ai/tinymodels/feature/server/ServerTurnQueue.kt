package com.ai.tinymodels.feature.server

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job

internal enum class ServerTurnSource { API, CHAT, VOICE, GAME, IMAGE, SWITCH }
internal class ServerQueueFull : IllegalStateException("The inference queue is full.")
internal class ServerSharingEnded : CancellationException("Sharing ended")
internal class ServerNotIdle : IllegalStateException("The inference queue is not idle.")

/** The caller's own coroutine runs its turn. Cancellation unlinks exactly its ticket. */
internal class ServerTurnQueue(private val capacity: Int = 6) {
    init { require(capacity >= 0) }
    private class Ticket(val source: ServerTurnSource, val job: Job) {
        val ready = CompletableDeferred<Unit>()
    }
    internal data class Occupancy(val active: ServerTurnSource? = null, val waiting: Int = 0)
    private val lock = Any()
    private val pending = ArrayDeque<Ticket>()
    private var active: Ticket? = null
    private var closed = false
    private val drained = CompletableDeferred<Unit>()
    @Volatile internal var occupancy = Occupancy()
        private set
    @Volatile internal var onChange: () -> Unit = {}

    suspend fun <T> run(
        source: ServerTurnSource,
        idleOnly: Boolean = false,
        onQueued: (Boolean) -> Unit = {},
        block: suspend () -> T,
    ): T = coroutineScope {
        val ticket = Ticket(source, currentCoroutineContext().job)
        val wait = synchronized(lock) {
            if (closed) throw ServerSharingEnded()
            val queued = active != null
            if (idleOnly && queued) throw ServerNotIdle()
            if (queued && pending.size >= capacity) throw ServerQueueFull()
            if (queued) pending.addLast(ticket) else active = ticket
            publish()
            queued
        }
        try {
            if (wait) {
                onQueued(true)
                try { ticket.ready.await() } finally { onQueued(false) }
            }
            currentCoroutineContext().ensureActive()
            coroutineScope { block() }
        } finally {
            val next = synchronized(lock) {
                if (active === ticket) {
                    active = if (closed) null else pending.removeFirstOrNull()
                    publish()
                    if (closed) drained.complete(Unit)
                    active
                } else {
                    pending.remove(ticket)
                    publish()
                    null
                }
            }
            next?.ready?.complete(Unit)
        }
    }

    fun close() {
        val jobs = synchronized(lock) {
            closed = true
            val all = pending.map { it.job } + listOfNotNull(active?.job)
            pending.clear()
            if (active == null) drained.complete(Unit)
            publish()
            all
        }
        jobs.forEach { it.cancel(ServerSharingEnded()) }
    }

    suspend fun awaitDrained() = drained.await()

    private fun publish() {
        occupancy = Occupancy(active?.source, pending.size)
        onChange()
    }
}
