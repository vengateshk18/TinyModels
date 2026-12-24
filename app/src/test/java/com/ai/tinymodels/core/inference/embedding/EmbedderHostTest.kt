package com.ai.tinymodels.core.inference.embedding

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EmbedderHostTest {
    private var opened = 0
    private var closed = 0
    private var installed = true
    private var gate: CompletableDeferred<Unit>? = null

    private val host = EmbedderHost({ installed }) {
        opened++
        object : TextEmbedder {
            override suspend fun embed(texts: List<String>): List<FloatArray> {
                gate?.await()
                return texts.map { floatArrayOf(it.length.toFloat()) }
            }
            override suspend fun close() { closed++ }
        }
    }

    @Test
    fun `the model is loaded once for a room and freed when the room is left`() = runTest {
        val room = Any()
        host.retain(room)
        assertEquals(0, opened)
        assertEquals("query: hello".length.toFloat(), host.question("hello")!!.single())
        host.question("again")
        assertEquals(1, opened)
        assertEquals(0, closed)
        host.release(room)
        assertEquals(1, closed)
    }

    @Test
    fun `without anyone holding it the model is freed after each use`() = runTest {
        host.passages(listOf("a", "b"))
        assertEquals(1, opened)
        assertEquals(1, closed)
    }

    @Test
    fun `leaving while it works frees it only after the work`() = runTest {
        val room = Any()
        gate = CompletableDeferred()
        host.retain(room)
        val work = async { host.question("hello") }
        runCurrent()
        val left = async { host.release(room) }
        runCurrent()
        assertEquals(0, closed)
        gate!!.complete(Unit)
        work.await()
        left.await()
        assertEquals(1, closed)
    }

    @Test
    fun `two holders share one model`() = runTest {
        val first = Any()
        val second = Any()
        host.retain(first)
        host.retain(second)
        host.question("x")
        host.release(first)
        assertEquals(0, closed)
        host.release(second)
        assertEquals(1, closed)
    }

    @Test
    fun `without the download there are no vectors and nothing is loaded`() = runTest {
        installed = false
        assertNull(host.question("hello"))
        assertEquals(0, opened)
    }
}
