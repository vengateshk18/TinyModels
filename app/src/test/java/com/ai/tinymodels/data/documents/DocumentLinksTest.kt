package com.ai.tinymodels.data.documents

import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which files were sent with which prompt, and which ones a chat still answers from. */
class DocumentLinksTest {
    private val chats = mutableListOf<ChatDocumentEntity>()
    private val sent = mutableListOf<MessageDocumentEntity>()
    private val library = mutableSetOf("a", "b", "c", "old")
    private val sql = mockk<DocumentDao>(relaxUnitFun = true) {
        coEvery { find(any()) } answers {
            firstArg<List<String>>().filter { it in library }.map { DocumentEntity(it, it, "pdf", 1, 1, it, 1) }
        }
        coEvery { idsForChat(any()) } answers { chats.filter { it.chatId == firstArg<String>() }.sortedBy { it.addedAt }.map { it.documentId } }
        coEvery { attach(any()) } answers {
            val link = firstArg<ChatDocumentEntity>()
            if (chats.none { it.chatId == link.chatId && it.documentId == link.documentId }) chats += link
        }
        coEvery { detach(any(), any()) } answers { chats.removeAll { it.chatId == firstArg<String>() && it.documentId == secondArg<String>() } }
        coEvery { links(any()) } answers { sent.filter { it.chatId == firstArg<String>() }.sortedBy { it.position } }
        coEvery { link(any()) } answers { sent += firstArg<List<MessageDocumentEntity>>() }
        coEvery { unlink(any()) } answers { sent.removeAll { it.messageId in firstArg<List<String>>() } }
    }
    private val dao = object : DocumentDao by sql {
        override suspend fun send(chatId: String, messageId: String, ids: List<String>, now: Long) =
            super<DocumentDao>.send(chatId, messageId, ids, now)
        override suspend fun edit(chatId: String, messageId: String, ids: List<String>, removed: List<String>, now: Long) =
            super<DocumentDao>.edit(chatId, messageId, ids, removed, now)
        override suspend fun copy(from: String, to: String, messages: Map<String, String>, promptId: String, ids: List<String>, now: Long) =
            super<DocumentDao>.copy(from, to, messages, promptId, ids, now)
    }

    private fun files(message: String) = sent.filter { it.messageId == message }.sortedBy { it.position }.map { it.documentId }
    private suspend fun answersFrom(chat: String) = dao.idsForChat(chat)

    @Test fun `files keep their order with the prompt and the chat answers from them`() = runBlocking {
        dao.send("chat", "q1", listOf("b", "a"), 10)
        assertEquals(listOf("b", "a"), files("q1"))
        assertEquals(listOf("b", "a"), answersFrom("chat"))
    }

    @Test fun `a file deleted in the meantime is left out`() = runBlocking {
        library -= "a"
        dao.send("chat", "q1", listOf("a", "b"), 10)
        assertEquals(listOf("b"), files("q1"))
    }

    @Test fun `replacing a prompt forgets files only it or removed messages used`() = runBlocking {
        chats += ChatDocumentEntity("chat", "old", 1)
        dao.send("chat", "q1", listOf("a"), 10)
        dao.send("chat", "q2", listOf("a", "b"), 20)
        dao.send("chat", "q3", listOf("c"), 30)
        dao.edit("chat", "q2", emptyList(), removed = listOf("a2", "q3", "a3"), now = 40)
        assertEquals(emptyList<String>(), files("q2"))
        assertEquals(listOf("a"), files("q1"))
        assertEquals("a is still in q1, old was added before prompts had files", listOf("old", "a"), answersFrom("chat"))
    }

    @Test fun `a new file in an edited prompt replaces the old one`() = runBlocking {
        dao.send("chat", "q1", listOf("a"), 10)
        dao.edit("chat", "q1", listOf("b"), removed = emptyList(), now = 20)
        assertEquals(listOf("b"), files("q1"))
        assertEquals(listOf("b"), answersFrom("chat"))
    }

    @Test fun `asking in a new chat copies earlier files and leaves this chat alone`() = runBlocking {
        chats += ChatDocumentEntity("chat", "old", 1)
        dao.send("chat", "q1", listOf("a"), 10)
        dao.send("chat", "q2", listOf("b"), 20)
        dao.copy("chat", "new", mapOf("q1" to "n1"), "n2", listOf("c"), 30)
        assertEquals(listOf("a"), files("n1"))
        assertEquals(listOf("c"), files("n2"))
        assertEquals(listOf("old", "a", "c"), answersFrom("new"))
        assertEquals(listOf("b"), files("q2"))
        assertEquals(listOf("old", "a", "b"), answersFrom("chat"))
    }

    @Test fun `a file removed from the chat stays removed in the copy`() = runBlocking {
        dao.send("chat", "q1", listOf("a"), 10)
        dao.detach("chat", "a")
        dao.copy("chat", "new", mapOf("q1" to "n1"), "n2", emptyList(), 30)
        assertEquals(emptyList<String>(), answersFrom("new"))
    }
}
