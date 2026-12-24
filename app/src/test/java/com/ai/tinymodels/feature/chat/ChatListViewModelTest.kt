package com.ai.tinymodels.feature.chat

import android.content.Context
import com.ai.tinymodels.domain.model.ChatSummary
import com.ai.tinymodels.domain.model.DownloadedModel
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.domain.repository.ChatRepository
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.ai.tinymodels.feature.chat.model.ChatListItem
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Feature tests for [ChatListViewModel]: renaming a chat, pinning a chat,
 * and the pinned-first ordering of the history list.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatListViewModelTest {

    private val context = mockk<Context>(relaxed = true)
    private val chatRepo = mockk<ChatRepository>(relaxed = true)
    private val modelRepo = mockk<ModelRepository>(relaxed = true)
    private val settingsRepo = mockk<SettingsRepository>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { chatRepo.observeChatSummaries() } returns flowOf(emptyList())
        every { modelRepo.observeDownloadedModels() } returns flowOf(emptyList<DownloadedModel>())
        every { modelRepo.observeDownloadedFiles() } returns flowOf(emptyList())
        every { context.getString(any()) } returns "stub"
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm() = ChatListViewModel(context, chatRepo, modelRepo, settingsRepo)

    @Test
    fun `chat list uses the original filename stem for imported models`() = runTest {
        val importedChat = ChatSummary(
            id = "imported-chat",
            title = "Local chat",
            modelId = "Gemma/3/4B/Q4",
            lastMessagePreview = null,
            updatedAt = 100
        )
        val catalogChat = importedChat.copy(id = "catalog-chat", modelId = "google/gemma-3-4b-it")
        every { chatRepo.observeChatSummaries() } returns flowOf(listOf(importedChat, catalogChat))
        val importedFile = DownloadedModelFile(
            modelId = importedChat.modelId,
            fileName = "Gemma_3_4B_Q4.gguf",
            status = FileDownloadStatus.DOWNLOADED,
            sizeBytes = 42,
            localPath = null,
            error = null,
            isImported = true,
            format = ModelFormat.GGUF
        )
        val catalogFile = importedFile.copy(
            modelId = catalogChat.modelId,
            fileName = "gemma-3-4b-it-Q4.gguf",
            isImported = false
        )
        every { modelRepo.observeDownloadedFiles() } returns flowOf(listOf(importedFile, catalogFile))

        val chats = vm().chats.first { it.isNotEmpty() }.associateBy { it.id }

        val importedRow = chats.getValue(importedChat.id)
        assertEquals("Gemma_3_4B_Q4", importedRow.modelDisplayName)
        assertEquals(importedChat.modelId, importedRow.modelId)
        assertEquals("gemma-3-4b-it", chats.getValue(catalogChat.id).modelDisplayName)
    }

    // ---- Title sanitising ----

    @Test
    fun `sanitize trims surrounding whitespace`() {
        assertEquals("Trip ideas", sanitizeChatTitle("  Trip ideas  "))
    }

    @Test
    fun `sanitize collapses internal whitespace and newlines`() {
        assertEquals("My long title", sanitizeChatTitle("My   long\n\ntitle"))
    }

    @Test
    fun `sanitize rejects blank titles`() {
        assertNull(sanitizeChatTitle("   "))
        assertNull(sanitizeChatTitle(""))
        assertNull(sanitizeChatTitle("\n\t "))
    }

    @Test
    fun `sanitize caps the title length`() {
        val long = "a".repeat(200)
        assertEquals(MAX_CHAT_TITLE_LENGTH, sanitizeChatTitle(long)?.length)
    }

    @Test
    fun `sanitize does not leave a trailing space after truncating`() {
        // 59 a's, then a space, then more text — the cut lands on the space.
        val raw = "a".repeat(MAX_CHAT_TITLE_LENGTH - 1) + " bcd"
        assertEquals("a".repeat(MAX_CHAT_TITLE_LENGTH - 1), sanitizeChatTitle(raw))
    }

    // ---- Rename ----

    @Test
    fun `rename persists the sanitized title`() = runTest {
        vm().renameChat("chat-1", "  New   name  ")
        coVerify { chatRepo.renameChat("chat-1", "New name") }
    }

    @Test
    fun `rename ignores a blank title`() = runTest {
        vm().renameChat("chat-1", "    ")
        coVerify(exactly = 0) { chatRepo.renameChat(any(), any()) }
    }

    // ---- Pin ----

    @Test
    fun `togglePin pins an unpinned chat`() = runTest {
        vm().togglePin(item(id = "chat-1", isPinned = false))
        coVerify { chatRepo.setChatPinned("chat-1", true) }
    }

    @Test
    fun `togglePin unpins a pinned chat`() = runTest {
        vm().togglePin(item(id = "chat-1", isPinned = true))
        coVerify { chatRepo.setChatPinned("chat-1", false) }
    }

    // ---- Ordering ----

    @Test
    fun `pinned chats sort before unpinned ones`() {
        val unpinnedNewest = item(id = "a", isPinned = false, updatedAt = 300)
        val pinnedOldest = item(id = "b", isPinned = true, updatedAt = 100)
        val unpinnedOlder = item(id = "c", isPinned = false, updatedAt = 200)

        val sorted = listOf(unpinnedNewest, unpinnedOlder, pinnedOldest).sortedForDisplay()

        assertEquals(listOf("b", "a", "c"), sorted.map { it.id })
    }

    @Test
    fun `chat list scrolls to the newest chat when it changes`() {
        assertTrue(shouldScrollChatListToNewest(previousNewestChatId = null, newestChatId = "new"))
        assertTrue(shouldScrollChatListToNewest(previousNewestChatId = "old", newestChatId = "new"))
        assertFalse(shouldScrollChatListToNewest(previousNewestChatId = "same", newestChatId = "same"))
        assertFalse(shouldScrollChatListToNewest(previousNewestChatId = "old", newestChatId = null))
    }

    @Test
    fun `newest chat index accounts for pinned section and headers`() {
        val pinnedOld = item(id = "pinned-old", isPinned = true, updatedAt = 100)
        val pinnedNew = item(id = "pinned-new", isPinned = true, updatedAt = 400)
        val unpinnedNew = item(id = "recent-new", isPinned = false, updatedAt = 500)
        val unpinnedOld = item(id = "recent-old", isPinned = false, updatedAt = 200)
        val chats = listOf(pinnedOld, pinnedNew, unpinnedNew, unpinnedOld)

        assertEquals("recent-new", newestChatId(chats))
        // pinned header + 2 pinned rows + recent header + first recent row
        assertEquals(4, newestChatScrollIndex(chats))
        assertNull(newestChatScrollIndex(emptyList()))
    }

    @Test
    fun `newest chat index counts an ad placed above it`() {
        val pinned = List(4) { item(id = "p$it", isPinned = true, updatedAt = it.toLong()) }
        val newest = item(id = "new", isPinned = false, updatedAt = 100)
        // pinned header + 4 pinned rows + ad + recent header
        assertEquals(7, newestChatScrollIndex(pinned + newest))
    }

    // ---- Rename dialog cursor ----

    @Test
    fun `rename opens with the whole title selected, not a cursor at the start`() {
        val title = "Trip ideas"
        val selection = renameSelection(title)

        assertEquals(0, selection.start)
        assertEquals(title.length, selection.end)
        // A collapsed range would be a bare cursor — the bug being fixed.
        assertFalse(selection.collapsed)
    }

    @Test
    fun `rename selection is empty when the title is empty`() {
        val selection = renameSelection("")

        assertEquals(0, selection.start)
        assertEquals(0, selection.end)
    }

    private fun item(
        id: String,
        isPinned: Boolean,
        updatedAt: Long = 0
    ) = ChatListItem(
        id = id,
        title = "Chat $id",
        preview = null,
        updatedAt = updatedAt,
        isPinned = isPinned
    )
}
