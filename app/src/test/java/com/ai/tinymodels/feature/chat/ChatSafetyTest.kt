package com.ai.tinymodels.feature.chat

import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.feature.server.ServerModel
import com.ai.tinymodels.feature.server.ServerDispatch
import com.ai.tinymodels.feature.server.ServerRoute
import com.ai.tinymodels.feature.server.ServerTurnQueue
import com.ai.tinymodels.feature.server.ServerTurnSource
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineStart
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.common.DefaultDispatcherProvider
import com.ai.tinymodels.core.database.ChatDao
import com.ai.tinymodels.core.database.entities.ChatEntity
import com.ai.tinymodels.core.database.entities.MessageEntity
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.core.inference.skills.BuiltInSkills
import com.ai.tinymodels.core.inference.runtime.ChatSession
import com.ai.tinymodels.core.inference.runtime.ChatStreamChunk
import com.ai.tinymodels.core.inference.runtime.observePromptDispatch
import com.ai.tinymodels.core.inference.runtime.SessionRequest
import com.ai.tinymodels.core.inference.runtime.SessionInputBudget
import com.ai.tinymodels.data.repository.ChatActivityCipher
import com.ai.tinymodels.data.repository.ChatRepositoryImpl
import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.domain.model.BackendPreference
import com.ai.tinymodels.domain.model.ChatToolSelection
import com.ai.tinymodels.domain.model.InferenceSettings
import com.ai.tinymodels.domain.model.LoadedModel
import com.ai.tinymodels.domain.model.ThinkingMode
import com.ai.tinymodels.domain.model.WebSearchPage
import com.ai.tinymodels.domain.model.WebSearchResult
import com.ai.tinymodels.domain.model.WebSearchResults
import com.ai.tinymodels.domain.repository.WebSearchRepository
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.ai.tinymodels.feature.chat.model.ChatEvent
import com.ai.tinymodels.feature.chat.model.GenerationState
import com.ai.tinymodels.feature.chat.model.ReplyOutcome
import com.ai.tinymodels.feature.chat.model.ReplyPhase
import com.ai.tinymodels.feature.chat.model.ReplyPreparation
import com.ai.tinymodels.feature.chat.model.SearchOutcome
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import javax.crypto.KeyGenerator

/** Exercise the screen's MVI events with an in-memory substitute for the SQL primitives. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatSafetyTest {
    private val original = listOf(
        MessageEntity("q1", "old", "USER", "first", 1, 1),
        MessageEntity("a1", "old", "ASSISTANT", "one", 1, 2, completedAt = 2),
        MessageEntity("q2", "old", "USER", "second", 1, 3, imagePath = "photo.jpg"),
        MessageEntity("a2", "old", "ASSISTANT", "two", 1, 4, completedAt = 4, thinking = "notes")
    )
    // Linked order mirrors the DAO's rowid tie-breaker when both saves take one millisecond.
    private val rows = java.util.Collections.synchronizedMap(original.associateByTo(linkedMapOf()) { it.messageId })
    private val chats = ConcurrentHashMap(mapOf("old" to ChatEntity(
        "old", "Title", "model", 1, 4, temperature = 0.3, isPinned = true,
        compactedSummary = "earlier", compactedUpToCreatedAt = 2, compactionCount = 1
    )))
    private fun messages(id: String) = synchronized(rows) {
        rows.values.filter { it.chatId == id }.sortedBy { it.createdAt }
    }
    private val requests = CopyOnWriteArrayList<SessionRequest>()
    private val preferences = MutableStateFlow(AppSettings())
    private val web = mockk<WebSearchRepository>()
    private var beforeWebWrite: suspend (Boolean) -> Unit = {}
    private val inputs = CopyOnWriteArrayList<Pair<String, List<String>>>()
    private val savedState = SavedStateHandle(mapOf("chatId" to "old"))
    private val attached = ConcurrentHashMap<String, List<String>>()
    private var evidence: com.ai.tinymodels.domain.documents.Evidence? = null
    private val askedDocuments = CopyOnWriteArrayList<Pair<String, String?>>()
    private val sentFiles = ConcurrentHashMap<String, List<String>>()
    private val searchedIds = CopyOnWriteArrayList<List<String>>()
    private val documents = mockk<com.ai.tinymodels.data.documents.DocumentLibrary>(relaxed = true) {
        every { documents } returns flowOf(emptyList())
        every { searchModel } returns flowOf(com.ai.tinymodels.data.addons.AddOnState.Missing)
        every { forChat(any()) } returns flowOf(emptyList())
        every { sentFiles(any()) } answers { flowOf(sentFiles.toMap()) }
        coEvery { idsForMessage(any()) } answers { sentFiles[firstArg<String>()].orEmpty() }
        coEvery { sent(any(), any(), any()) } answers {
            sentFiles[secondArg()] = thirdArg()
            attached.merge(firstArg(), thirdArg<List<String>>()) { a, b -> a + b }
        }
        coEvery { edited(any(), any(), any(), any()) } answers { sentFiles[secondArg()] = thirdArg() }
        coEvery { idsForChat(any()) } answers { attached[firstArg<String>()].orEmpty() }
        coEvery { attach(any(), any()) } answers { attached.merge(firstArg(), listOf(secondArg<String>())) { a, b -> a + b } }
        coEvery { evidence(any(), any(), any(), any()) } answers { searchedIds.add(firstArg()); askedDocuments.add(secondArg<String>() to thirdArg()); evidence }
    }
    private lateinit var engine: ModelManager
    private lateinit var vm: ChatViewModel
    private lateinit var createRoom: (String) -> ChatViewModel
    private val rooms = CopyOnWriteArrayList<ChatViewModel>()
    private val review = mockk<com.ai.tinymodels.core.play.InAppReviewManager>(relaxed = true)
    private var sessionOccupancy: (() -> Int)? = null
    private var fixedInputTokens = 16
    private var supportsTools = false
    private var keyAvailable = true
    private val testKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private var reply: Flow<ChatStreamChunk> = flowOf(ChatStreamChunk.fromAnswer("replacement"))

    @Before fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val sql = mockk<ChatDao>(relaxUnitFun = true) {
            every { observeChatSummaries() } returns flowOf(emptyList())
            every { observeMessages(any()) } answers { flowOf(messages(firstArg())) }
            coEvery { getChat(any()) } answers { chats[firstArg<String>()] }
            coEvery { getReplyActivity(any()) } answers { chats[firstArg<String>()]?.replyActivity }
            coEvery { touchChat(any(), any(), any()) } answers {
                chats.computeIfPresent(firstArg()) { _, row -> row.copy(updatedAt = secondArg(), replyActivity = thirdArg()) }
            }
            coEvery { updateReplyActivity(any(), any()) } answers {
                chats.computeIfPresent(firstArg()) { _, row -> row.copy(replyActivity = secondArg()) }
            }
            coEvery { updateWebSearchEnabled(any(), any()) } coAnswers {
                beforeWebWrite(secondArg())
                chats.computeIfPresent(firstArg()) { _, row -> row.copy(webSearchEnabled = secondArg()) }
            }
            coEvery { updateInferenceSettings(any(), any(), any(), any(), any(), any()) } answers {
                chats.computeIfPresent(firstArg()) { _, row ->
                    row.copy(backend = secondArg(), temperature = thirdArg(), topK = arg(3),
                        topP = arg(4), systemInstruction = arg(5))
                }
            }
            coEvery { messageCount(any()) } answers { messages(firstArg()).size }
            coEvery { getMessages(any()) } answers { messages(firstArg()) }
            coEvery { upsertChat(any()) } answers { firstArg<ChatEntity>().let { chats[it.chatId] = it } }
            coEvery { upsertMessage(any()) } answers { firstArg<MessageEntity>().let { rows[it.messageId] = it } }
            coEvery { deleteMessage(any()) } answers { rows.remove(firstArg<String>()) }
            coEvery { removeChatWithMessages(any()) } answers { chats.remove(firstArg<String>()) }
        }
        val dao = object : ChatDao by sql {
            override suspend fun editPrompt(
                chatId: String, messageId: String, text: String, tokenCount: Int,
                confirmedRemovalIds: List<String>?, now: Long, imagePath: String?
            ) = super<ChatDao>.editPrompt(chatId, messageId, text, tokenCount, confirmedRemovalIds, now, imagePath)

            override suspend fun saveMessageAndTouch(message: MessageEntity, now: Long, activity: String?) =
                super<ChatDao>.saveMessageAndTouch(message, now, activity)
        }
        val session = mockk<ChatSession>(relaxed = true) {
            every { estimatedTokensInContext } answers { sessionOccupancy?.invoke() ?: requests.size * 12 }
            every { inputBudget } answers { SessionInputBudget(2048, fixedInputTokens) }
            every { send(any(), any()) } answers {
                inputs.add(firstArg<String>() to secondArg<List<String>>())
                reply
            }
        }
        engine = mockk<ModelManager> {
            every { loadedModelId } returns "model"
            every { activeRuntimeSupportsTools } answers { supportsTools }
            every { isVisionModelLoaded } returns true
            every { activeMaxNumTokens } returns 2048
            every { engineState } returns MutableStateFlow(
                ModelManager.EngineState.Ready(LoadedModel("model", BackendPreference.CPU, 2048, true))
            )
            coEvery { createSession(any(), any()) } answers { requests.add(firstArg()); session }
            coEvery { summarizeChatSession(any(), any(), any()) } returns null
        }
        val models = mockk<ModelRepository> {
            every { observeDownloadedModels() } returns flowOf(emptyList())
            every { observeDownloadedFiles() } returns flowOf(emptyList())
        }
        val settings = mockk<SettingsRepository> {
            every { this@mockk.settings } returns preferences
            coEvery { getSettings() } coAnswers { preferences.first() }
        }
        val dispatchers = DefaultDispatcherProvider()
        createRoom = { id ->
            savedState["chatId"] = id
            val cipher = ChatActivityCipher { check(keyAvailable); testKey }
            ChatViewModel(
                savedState, engine, ChatRepositoryImpl(dao, dispatchers, cipher, mockk {
                    every { observeWallpaper(any()) } returns flowOf(null)
                    coEvery { cleanWallpapers() } returns Unit
                }), models, settings,
                web, review, mockk(relaxed = true), dispatchers,
                com.ai.tinymodels.feature.chat.tools.ChatToolbox(
                    com.ai.tinymodels.data.skills.SkillRepository(
                        java.nio.file.Files.createTempDirectory("skills").toFile(), kotlinx.coroutines.Dispatchers.Unconfined
                    ),
                    mockk(relaxed = true)
                ),
                documents
            ).also(rooms::add)
        }
        vm = createRoom("old")
        runBlocking {
            withTimeout(5000) {
                vm.uiState.first { it.isModelReady && it.messages.size == 4 && it.contextUsage.usedTokens == 12 }
            }
        }
    }

    private suspend fun reopen(id: String = "old"): com.ai.tinymodels.feature.chat.model.ChatUiState {
        close(vm)
        vm = createRoom(id)
        return withTimeout(5000) {
            vm.uiState.first { it.activeChatId == id && it.messages.isNotEmpty() && it.contextUsage.usedTokens > 0 }
        }
    }

    // These rooms run on the real Default dispatcher, so cancel() alone returns
    // while a turn is still finishing. Wait for it before Main is reset.
    private suspend fun close(room: ChatViewModel) {
        withTimeout(5000) { room.viewModelScope.coroutineContext.job.cancelAndJoin() }
    }

    private suspend fun closeRooms() {
        rooms.forEach { close(it) }
    }

    @After fun tearDown() {
        runBlocking { closeRooms() }
        Dispatchers.resetMain()
    }

    @Test fun closingRoomsWaitsForTheTurnStillRunningAfterItsReplyIsShown() = runBlocking {
        // The reply is committed and canSend is true before the turn finishes on
        // Dispatchers.Default and resumes on Main. Closing must not leave that
        // tail running past resetMain, or it fails a later test's runTest.
        val inTail = CountDownLatch(1)
        val releaseTail = CountDownLatch(1)
        every { review.recordSuccessfulChatAndShouldPrompt() } answers {
            inTail.countDown()
            releaseTail.await()
            false
        }
        vm.onEvent(ChatEvent.SendMessage("question"))
        withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertTrue(inTail.await(5, TimeUnit.SECONDS))
        thread { Thread.sleep(100); releaseTail.countDown() }
        closeRooms()
        assertTrue(
            "A closed room still has a running coroutine",
            rooms.all { it.viewModelScope.coroutineContext.job.children.none() }
        )
    }

    private fun serverFile(name: String) = ServerModel(
        DownloadedModelFile("model", name, FileDownloadStatus.DOWNLOADED, 100L, "/models", null),
        "/models/$name",
    )

    @Test fun queuedRoomVoiceUsesFileSelectedByEarlierApiAndOnlyRoomHistory() = runBlocking {
        val a = serverFile("a.gguf")
        val b = serverFile("b.gguf")
        val route = ServerRoute(Any(), a, ServerTurnQueue()) { }
        val claimed = CopyOnWriteArrayList<String>()
        coEvery { engine.loadModel(any(), any(), any(), any(), any(), any(), any(), any()) } answers {
            claimed += secondArg<java.io.File>().absolutePath
            AppResult.Success(LoadedModel("model", BackendPreference.CPU, 2048, true))
        }
        val resumeApi = CompletableDeferred<Unit>()
        ServerDispatch.install(route)
        try {
            val api = launch(start = CoroutineStart.UNDISPATCHED) {
                route.turns.run(ServerTurnSource.API) { resumeApi.await(); route.select(b) }
            }
            vm.uiState.first { it.serverControlsModel && it.serverModelFile == a.file.fileName }
            vm.onEvent(ChatEvent.SetVoiceMode(active = true, sharedRoom = true))
            var answeredBy: ServerTurnSource? = null
            reply = flow {
                answeredBy = route.turns.occupancy.active
                emit(ChatStreamChunk.fromAnswer("voice answer"))
            }
            vm.onEvent(ChatEvent.SendMessage("spoken follow-up"))
            withTimeout(5000) { vm.uiState.first { it.serverQueued } }
            // Leaving shared Voice returns to the same room; the queued turn stays in FIFO.
            vm.onEvent(ChatEvent.SetVoiceMode(active = false, sharedRoom = true))
            assertTrue(vm.uiState.value.serverQueued)
            assertEquals(original, messages("old"))
            assertTrue(claimed.isEmpty())
            resumeApi.complete(Unit)
            api.join()
            val done = withTimeout(5000) { vm.uiState.first { it.generation == GenerationState.IDLE && it.messages.last().text == "voice answer" } }
            assertEquals(ServerTurnSource.VOICE, answeredBy)
            assertEquals(listOf(b.path), claimed.toList())
            assertEquals(b.file.fileName, done.serverModelFile)
            assertEquals(listOf("second", "two"), requests.last().history.map { it.text })
            assertEquals(listOf("spoken follow-up"), inputs.map { it.first })
            assertEquals("old", done.activeChatId)
        } finally {
            resumeApi.complete(Unit)
            route.close()
            ServerDispatch.remove(route)
        }
    }

    @Test fun composerCanQueueDuringAnApiModelSwitchBeforeTheNewFileIsReady() = runBlocking {
        val loader = CompletableDeferred<Unit>()
        val entered = CompletableDeferred<Unit>()
        val route = ServerRoute(Any(), serverFile("a.gguf"), ServerTurnQueue()) {
            entered.complete(Unit)
            loader.await()
        }
        ServerDispatch.install(route)
        try {
            val api = launch(start = CoroutineStart.UNDISPATCHED) {
                route.turns.run(ServerTurnSource.API) { route.select(serverFile("b.gguf")) }
            }
            entered.await()
            val loading = withTimeout(5000) { vm.uiState.first {
                it.serverControlsModel && it.model == com.ai.tinymodels.feature.chat.model.ModelChipState.Loading
            } }
            assertTrue(loading.canSend)
            vm.onEvent(ChatEvent.SendMessage("wait for the new file"))
            withTimeout(5000) { vm.uiState.first { it.serverQueued } }
            vm.onEvent(ChatEvent.CancelGeneration)
            withTimeout(5000) { vm.uiState.first { it.generation == GenerationState.IDLE } }
            assertEquals(original, messages("old"))
            loader.complete(Unit)
            api.join()
        } finally {
            loader.complete(Unit)
            route.close()
            ServerDispatch.remove(route)
        }
    }

    @Test fun withdrawingQueuedComposerPreservesDraftAndCommittedRoom() = runBlocking {
        val route = ServerRoute(Any(), serverFile("a.gguf"), ServerTurnQueue()) { }
        val gate = CompletableDeferred<Unit>()
        ServerDispatch.install(route)
        try {
            val api = launch(start = CoroutineStart.UNDISPATCHED) {
                route.turns.run(ServerTurnSource.API) { gate.await() }
            }
            vm.uiState.first { it.serverControlsModel }
            var cleared = false
            vm.sendFromComposer("keep my draft", "content://pending-photo") { cleared = true }
            withTimeout(5000) { vm.uiState.first { it.serverQueued } }
            vm.onEvent(ChatEvent.CancelGeneration)
            withTimeout(5000) { vm.uiState.first { it.generation == GenerationState.IDLE && !it.serverQueued } }
            assertFalse(cleared)
            assertEquals(original, messages("old"))
            assertTrue(inputs.isEmpty())
            assertEquals(0, route.turns.occupancy.waiting)
            gate.complete(Unit)
            api.join()
        } finally {
            gate.complete(Unit)
            route.close()
            ServerDispatch.remove(route)
        }
    }

    @Test fun fullServerQueueRejectsVoiceWithoutClaimingTheDraftOrLockingTheMic() = runBlocking {
        val route = ServerRoute(Any(), serverFile("a.gguf"), ServerTurnQueue(capacity = 0)) { }
        val gate = CompletableDeferred<Unit>()
        ServerDispatch.install(route)
        try {
            val api = launch(start = CoroutineStart.UNDISPATCHED) {
                route.turns.run(ServerTurnSource.API) { gate.await() }
            }
            withTimeout(5000) { vm.uiState.first { it.serverControlsModel } }
            vm.onEvent(ChatEvent.SetVoiceMode(active = true, sharedRoom = true))
            var accepted = false
            vm.sendFromComposer("rejected speech", null) { accepted = true }
            val rejected = withTimeout(5000) { vm.uiState.first { it.error != null } }
            assertEquals(GenerationState.IDLE, rejected.generation)
            assertFalse(rejected.serverQueued)
            assertTrue(rejected.isModelReady)
            assertFalse(accepted)
            assertEquals(original, messages("old"))
            assertTrue(inputs.isEmpty())
            assertEquals(ServerTurnSource.API, route.turns.occupancy.active)
            gate.complete(Unit)
            api.join()
        } finally {
            gate.complete(Unit)
            route.close()
            ServerDispatch.remove(route)
        }
    }

    @Test fun queuedSpeechDoesNotCrossServerShutdownAndRestart() = runBlocking {
        val originalRoute = ServerRoute(Any(), serverFile("a.gguf"), ServerTurnQueue()) { }
        val restarted = ServerRoute(Any(), serverFile("b.gguf"), ServerTurnQueue()) { }
        val gate = CompletableDeferred<Unit>()
        ServerDispatch.install(originalRoute)
        try {
            val api = launch(start = CoroutineStart.UNDISPATCHED) {
                originalRoute.turns.run(ServerTurnSource.API) { gate.await() }
            }
            withTimeout(5000) { vm.uiState.first { it.serverControlsModel } }
            vm.onEvent(ChatEvent.SetVoiceMode(active = true, sharedRoom = false))
            var accepted = false
            vm.sendFromComposer("stop this old turn", null) { accepted = true }
            withTimeout(5000) { vm.uiState.first { it.serverQueued } }
            originalRoute.close()
            api.join()
            ServerDispatch.remove(originalRoute)
            val unshared = withTimeout(5000) { vm.uiState.first { !it.serverControlsModel } }
            assertTrue(unshared.isModelReady)
            ServerDispatch.install(restarted)
            val ready = withTimeout(5000) { vm.uiState.first {
                it.serverModelFile == "b.gguf" && it.generation == GenerationState.IDLE
            } }
            assertFalse(ready.serverQueued)
            assertFalse(accepted)
            assertTrue(inputs.isEmpty())
            assertEquals(0, restarted.turns.occupancy.waiting)
            assertEquals(original, messages("old"))
        } finally {
            gate.complete(Unit)
            originalRoute.close()
            ServerDispatch.remove(originalRoute)
            restarted.close()
            ServerDispatch.remove(restarted)
        }
    }

    @Test fun apiLoadFailureDoesNotLeaveChatPresentingTheModelAsLoading() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val fail = CompletableDeferred<Unit>()
        val route = ServerRoute(Any(), serverFile("a.gguf"), ServerTurnQueue()) {
            entered.complete(Unit)
            fail.await()
            error("Fake model load failure")
        }
        ServerDispatch.install(route)
        try {
            val api = launch(start = CoroutineStart.UNDISPATCHED) {
                runCatching { route.turns.run(ServerTurnSource.API) { route.select(serverFile("b.gguf")) } }
            }
            entered.await()
            withTimeout(5000) { vm.uiState.first { it.serverControlsModel && it.canSend } }
            var accepted = false
            vm.sendFromComposer("do not lose this prompt", null) { accepted = true }
            withTimeout(5000) { vm.uiState.first { it.serverQueued } }
            fail.complete(Unit)
            api.join()
            val stopped = withTimeout(5000) { vm.uiState.first { it.error != null && !it.canSend } }
            assertTrue(stopped.model is com.ai.tinymodels.feature.chat.model.ModelChipState.Error)
            assertTrue(stopped.serverControlsModel)
            assertFalse(stopped.serverQueued)
            assertFalse(accepted)
            assertTrue(inputs.isEmpty())
            assertEquals(original, messages("old"))
        } finally {
            fail.complete(Unit)
            route.close()
            ServerDispatch.remove(route)
        }
    }

    @Test fun roomVoiceRoundTripKeepsThinkingSessionAndStreamingAnswer() = runBlocking {
        // A real reasoning setting change rebuilds the native session once.
        preferences.value = preferences.value.copy(thinkingMode = ThinkingMode.THINKING)
        val before = withTimeout(5000) { vm.uiState.first { it.contextUsage.usedTokens == 24 } }
        assertEquals(ThinkingMode.THINKING, requests.last().thinkingMode)
        vm.onEvent(ChatEvent.SetVoiceMode(active = true, sharedRoom = true))
        // An unrelated settings emission while speaking must not silently change
        // the native thinking mode or replay the history.
        preferences.value = preferences.value.copy(showThinking = false)
        val voice = withTimeout(5000) { vm.uiState.first { !it.showThinking } }
        assertTrue(voice.voiceModeActive)
        assertEquals(ThinkingMode.THINKING, voice.thinkingMode)
        assertEquals(before.messages, voice.messages)
        assertEquals(before.activeChatId, voice.activeChatId)
        assertEquals(before.model, voice.model)
        val finish = CompletableDeferred<Unit>()
        reply = flow {
            emit(ChatStreamChunk(answer = "started", thinking = "notes"))
            finish.await()
            emit(ChatStreamChunk(answer = "finished", thinking = "notes"))
        }
        vm.onEvent(ChatEvent.SendMessage("spoken follow-up"))
        val speaking = withTimeout(5000) { vm.uiState.first { it.messages.last().text == "started" } }
        vm.onEvent(ChatEvent.SetVoiceMode(active = false, sharedRoom = true))
        val back = vm.uiState.value
        assertFalse(back.voiceModeActive)
        assertEquals(GenerationState.GENERATING, back.generation)
        assertEquals(speaking.streamingMessageId, back.streamingMessageId)
        assertEquals(ReplyPhase.RESPONDING, back.replyTimeline?.activePhase)
        assertEquals(speaking.replyTimeline, back.replyTimeline)
        assertEquals(ThinkingMode.THINKING, back.thinkingMode)
        finish.complete(Unit)
        val done = withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertEquals("finished", done.messages.last().text)
        assertEquals(before.activeChatId, done.activeChatId)
        assertEquals(listOf("spoken follow-up"), inputs.map { it.first })
        assertEquals(2, requests.size)
    }

    @Test fun oversizedPromptDoesNotReachTheModel() = runBlocking {
        vm.onEvent(ChatEvent.SendMessage("文".repeat(1800)))
        val done = withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertTrue(done.error != null)
        assertTrue(inputs.isEmpty())
    }

    @Test fun aTurnRejectedByContextIsNotSavedToTheConversation() = runBlocking {
        val prompt = "a".repeat(1600)
        sessionOccupancy = { 1200 }
        fixedInputTokens = 1200
        assertFalse(vm.validateDraftContext(prompt, hasPhoto = false))
        var accepted = false
        vm.sendFromComposer(prompt, null) { accepted = true }
        val done = withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertTrue(done.error != null)
        assertFalse(accepted)
        assertTrue(inputs.isEmpty())
        assertEquals(original, messages("old"))
    }

    @Test fun searchExcerptsCannotDisplaceAQuestionThatAlreadyFits() = runBlocking {
        val prompt = "search the web for " + "天".repeat(1490)
        val result = WebSearchResult("Headline", "https://example.org/news", "和".repeat(2200))
        coEvery { web.search(any(), any(), any(), any()) } coAnswers {
            WebSearchResults(firstArg(), listOf(result), leadText = "雪".repeat(1200))
        }
        vm.onEvent(ChatEvent.ToggleWebSearch(true))
        withTimeout(5000) { vm.uiState.first { it.contextUsage.usedTokens == 24 } }
        vm.onEvent(ChatEvent.SendMessage(prompt))
        val done = withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertEquals("replacement", done.messages.last().text)
        assertTrue(inputs.single().first.endsWith(prompt))
        assertTrue(done.messages.last().webSearchSources.isEmpty())
    }

    @Test fun anIncomingTurnRebuildsNearFullContextWithoutReplayingItsPrompt() = runBlocking {
        val prompt = "new follow-up"
        sessionOccupancy = { if (requests.size == 1) 1534 else 12 }
        vm.onEvent(ChatEvent.SendMessage(prompt))
        val done = withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertEquals("replacement", done.messages.last().text)
        assertEquals(listOf(prompt), inputs.map { it.first })
        assertTrue(requests.size >= 2)
        assertTrue(requests.last().pendingInputTokens > 0)
        assertFalse(requests.last().history.any { it.text == prompt })
    }

    @Test fun timelineTracksObservedThinkingAndAnswer() = runBlocking {
        reply = flowOf(ChatStreamChunk(thinking = "private"), ChatStreamChunk(answer = "answer", thinking = "private"))
        vm.onEvent(ChatEvent.SendMessage("question"))
        val done = withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertEquals("answer", done.messages.last().text)
        val timeline = requireNotNull(done.replyTimeline)
        assertEquals(ReplyOutcome.COMPLETE, timeline.outcome)
        assertEquals(listOf(ReplyPhase.PREPARING, ReplyPhase.THINKING, ReplyPhase.RESPONDING),
            timeline.steps.map { it.phase })
        assertTrue(timeline.steps.all { it.durationMs != null && it.durationMs >= 0 })
        assertFalse(timeline.toString().contains("private"))
        vm.onEvent(ChatEvent.NewChat)
        assertEquals(null, vm.uiState.value.replyTimeline)
    }

    @Test fun timelineRestoresTheSpecificInputsAndSeparatesToolsOfferedFromToolsCalled() = runBlocking {
        supportsTools = true
        chats.computeIfPresent("old") { _, row ->
            row.copy(
                systemInstruction = "Private custom instructions",
                toolSelection = ChatToolSelection(
                    tools = setOf("device_snapshot"),
                    skills = setOf(BuiltInSkills.EXACT_MATH, BuiltInSkills.SHORT_ANSWERS)
                ).encode()
            )
        }
        reopen()
        reply = flow {
            observePromptDispatch()
            val dispatch = requireNotNull(vm.uiState.value.replyTimeline)
            assertEquals(ReplyPreparation.PROMPT_SENT, dispatch.steps.last().preparation)
            assertEquals(listOf("Exact math", "Short answers"), dispatch.inputs?.skills)
            requests.last().tools.single { it.spec.name == "calculator" }.run(mapOf("expression" to "2+2"))
            // Later inference rounds reuse the turn observer without claiming a new user prompt.
            observePromptDispatch()
            emit(ChatStreamChunk.fromAnswer("answer"))
        }
        vm.onEvent(ChatEvent.Regenerate("a2"))
        val done = withTimeout(5000) { vm.uiState.first { it.canSend } }
        val timeline = requireNotNull(done.replyTimeline)
        val supplied = requireNotNull(timeline.inputs)
        assertEquals(listOf("Exact math", "Short answers"), supplied.skills)
        assertEquals(setOf("calculator", "device_snapshot"), supplied.availableTools.toSet())
        assertEquals(listOf("calculator"), timeline.steps.filter { it.phase == ReplyPhase.USING_TOOL }.map { it.toolName })
        assertEquals(1, supplied.photoCount)
        assertTrue(supplied.hasSummary)
        assertTrue(supplied.hasCustomInstructions)
        assertFalse(timeline.toString().contains("photo.jpg"))
        assertFalse(timeline.toString().contains("Private custom instructions"))
        val restored = requireNotNull(reopen().replyTimeline)
        assertEquals(supplied, restored.inputs)
        assertEquals(
            listOf(ReplyPhase.PREPARING, ReplyPhase.PREPARING, ReplyPhase.USING_TOOL, ReplyPhase.PREPARING, ReplyPhase.RESPONDING),
            restored.steps.map { it.phase }
        )
        assertEquals(listOf(ReplyPreparation.PROMPT_SENT, ReplyPreparation.RESUMING),
            restored.steps.mapNotNull { it.preparation })
        assertEquals(listOf("calculator"), restored.steps.filter { it.phase == ReplyPhase.USING_TOOL }.map { it.toolName })
    }

    @Test fun timelineDistinguishesModelRequestedWebSearchFromAutomaticSearch() = runBlocking {
        supportsTools = true
        coEvery { web.search(any(), any(), any(), any()) } coAnswers {
            WebSearchResults(firstArg(), emptyList())
        }
        vm.onEvent(ChatEvent.ToggleWebSearch(true))
        withTimeout(5000) { vm.uiState.first { it.contextUsage.usedTokens == 24 } }
        reply = flow {
            requests.last().tools.single { it.spec.name == "web_search" }.run(mapOf("query" to "actual lookup"))
            emit(ChatStreamChunk.fromAnswer("answer"))
        }
        vm.onEvent(ChatEvent.SendMessage("search the web for Chennai weather"))
        val done = withTimeout(5000) { vm.uiState.first { it.canSend } }
        val searches = done.replyTimeline!!.steps.filter { it.phase == ReplyPhase.SEARCHING }
        assertEquals(listOf("Chennai weather", "actual lookup"), searches.map { it.query })
        assertEquals(listOf(null, "web_search"), searches.map { it.toolName })
        assertEquals("web_search", reopen().replyTimeline!!.steps.last { it.phase == ReplyPhase.SEARCHING }.toolName)
    }

    @Test fun searchTracesTheActualQueryAndSeparatesResultsFromReadPages() = runBlocking {
        val first = WebSearchResult("Result", "https://example.org/news", "text")
        val second = WebSearchResult("Second", "https://other.org/", "text")
        val searchStarted = CompletableDeferred<Unit>()
        val resumeSearch = CompletableDeferred<Unit>()
        val resumeModel = CompletableDeferred<Unit>()
        coEvery { web.search(any(), any(), any(), any()) } coAnswers {
            searchStarted.complete(Unit)
            resumeSearch.await()
            WebSearchResults(firstArg(), listOf(first, second), pages = listOf(
                WebSearchPage(second.url, second.title, second.displayHost, "page contents")
            ))
        }
        vm.onEvent(ChatEvent.ToggleWebSearch(true))
        withTimeout(5000) { vm.uiState.first { it.contextUsage.usedTokens == 24 } }
        reply = flow {
            emit(ChatStreamChunk(thinking = "notes"))
            resumeModel.await()
            emit(ChatStreamChunk(answer = "answer", thinking = "notes"))
        }
        vm.onEvent(ChatEvent.SendMessage("search the web for Chennai weather"))
        withTimeout(5000) { searchStarted.await() }
        val search = requireNotNull(vm.uiState.value.replyTimeline)
        assertEquals(ReplyPhase.SEARCHING, search.activePhase)
        assertEquals("Chennai weather", search.steps.last().query)
        resumeSearch.complete(Unit)
        val thinking = withTimeout(5000) { vm.uiState.first { it.messages.last().thinking == "notes" && it.messages.last().isStreaming } }
        assertEquals(ReplyPhase.THINKING, thinking.replyTimeline?.activePhase)
        resumeModel.complete(Unit)
        val done = withTimeout(5000) { vm.uiState.first { it.canSend } }
        val result = done.replyTimeline!!.steps.single { it.phase == ReplyPhase.SEARCHING }
        assertEquals(listOf(first.url, second.url), result.results.map { it.url })
        assertEquals(listOf(second.url), result.openedUrls)
        assertEquals(SearchOutcome.FOUND, result.searchOutcome)
        assertFalse(result.toString().contains("page contents"))
        reply = flowOf(ChatStreamChunk.fromAnswer("next"))
        vm.onEvent(ChatEvent.SendMessage("what is its name?"))
        val next = withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertTrue(next.messages.last().webSearchSources.isNotEmpty())
        assertEquals(next.messages.last().webSearchSources.size, next.replyTimeline?.inputs?.webSourceCount)
        assertTrue(next.replyTimeline!!.steps.none { it.phase == ReplyPhase.SEARCHING })
    }

    @Test fun freshRoomRestoresSearchDetailsAndNewPromptInvalidatesThem() = runBlocking {
        val one = WebSearchResult("One", "https://example.org/news?id=1", "snippet")
        val two = WebSearchResult("Two", "https://other.org/story", "snippet")
        coEvery { web.search(any(), any(), any(), any()) } coAnswers {
            WebSearchResults(firstArg(), listOf(one, two), pages = listOf(
                WebSearchPage(two.url, two.title, two.displayHost, "page contents")
            ))
        }
        vm.onEvent(ChatEvent.ToggleWebSearch(true))
        withTimeout(5000) { vm.uiState.first { it.contextUsage.usedTokens == 24 } }
        vm.onEvent(ChatEvent.SendMessage("search the web for Chennai weather"))
        val done = withTimeout(5000) { vm.uiState.first { it.canSend } }
        val stored = requireNotNull(chats["old"]?.replyActivity)
        assertFalse(stored.contains("Chennai weather"))
        val restored = requireNotNull(reopen().replyTimeline)
        assertEquals(done.replyTimeline!!.steps.map { it.durationMs }, restored.steps.map { it.durationMs })
        val result = restored.steps.single { it.phase == ReplyPhase.SEARCHING }
        assertEquals("Chennai weather", result.query)
        assertEquals(SearchOutcome.FOUND, result.searchOutcome)
        assertEquals(listOf("example.org", "other.org"), result.results.map { it.displayHost })
        assertEquals(listOf("https://other.org"), result.openedUrls)
        assertTrue(result.results.all { it.snippet.isEmpty() && it.title.isEmpty() })
        reply = flow { awaitCancellation() }
        vm.onEvent(ChatEvent.SendMessage("new prompt"))
        withTimeout(5000) { vm.uiState.first { it.streamingMessageId != null } }
        assertEquals(null, chats["old"]?.replyActivity)
        vm.onEvent(ChatEvent.CancelGeneration)
        withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertEquals(ReplyOutcome.CANCELLED, reopen().replyTimeline?.outcome)
    }

    @Test fun stoppingDuringSearchDoesNotReportFailureOrStartTheModel() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        coEvery { web.search(any(), any(), any(), any()) } coAnswers {
            entered.complete(Unit)
            awaitCancellation()
        }
        vm.onEvent(ChatEvent.ToggleWebSearch(true))
        withTimeout(5000) { vm.uiState.first { it.contextUsage.usedTokens == 24 } }
        vm.onEvent(ChatEvent.SendMessage("search the web for weather"))
        withTimeout(5000) { entered.await() }
        vm.onEvent(ChatEvent.CancelGeneration)
        val done = withTimeout(5000) { vm.uiState.first { it.canSend } }
        val timeline = requireNotNull(done.replyTimeline)
        assertEquals(ReplyOutcome.CANCELLED, timeline.outcome)
        assertEquals(ReplyPhase.SEARCHING, timeline.steps.last().phase)
        assertEquals(null, timeline.steps.last().searchOutcome)
        assertEquals(null, timeline.inputs)
        assertTrue(inputs.isEmpty())
        assertEquals(null, done.error)
        assertEquals(ReplyOutcome.CANCELLED, reopen().replyTimeline?.outcome)
    }

    @Test fun openingRecentChatRestoresTheLastMeasuredTurn() = runBlocking {
        reply = flowOf(ChatStreamChunk(thinking = "private"), ChatStreamChunk(answer = "answer", thinking = "private"))
        vm.onEvent(ChatEvent.SendMessage("question"))
        val done = withTimeout(5000) { vm.uiState.first { it.canSend } }
        val original = requireNotNull(done.replyTimeline)
        vm.onEvent(ChatEvent.NewChat)
        assertEquals(null, vm.uiState.value.replyTimeline)
        vm.onEvent(ChatEvent.OpenChat("old"))
        val opened = withTimeout(5000) { vm.uiState.first { it.activeChatId == "old" && it.contextUsage.usedTokens == 24 } }
        val restored = requireNotNull(opened.replyTimeline) { "Recent chat lost its measured activity" }
        assertEquals(original.outcome, restored.outcome)
        assertEquals(original.steps.map { it.durationMs }, restored.steps.map { it.durationMs })
        assertEquals(null, restored.activePhase)
        assertEquals(restored, reopen().replyTimeline)
    }

    @Test fun missingKeystoreNeverBlocksReadingOrSavingAnAnswer() = runBlocking {
        vm.onEvent(ChatEvent.SendMessage("question"))
        withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertTrue(!chats["old"]?.replyActivity.isNullOrEmpty())
        keyAvailable = false
        val reopened = reopen()
        assertEquals(null, reopened.replyTimeline)
        assertEquals("replacement", reopened.messages.last().text)
        reply = flowOf(ChatStreamChunk.fromAnswer("next"))
        vm.onEvent(ChatEvent.SendMessage("again"))
        val finished = withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertEquals("next", finished.messages.last().text)
        assertEquals("next", messages("old").last().content)
        assertEquals(null, chats["old"]?.replyActivity)
    }

    @Test fun forkAndInPlaceEditCannotInheritOutdatedActivity() = runBlocking {
        vm.onEvent(ChatEvent.Regenerate("a2"))
        withTimeout(5000) { vm.uiState.first { it.canSend } }
        val originalActivity = requireNotNull(chats["old"]?.replyActivity)
        reply = flow { awaitCancellation() }
        vm.onEvent(ChatEvent.EditMessage("q2", "fork"))
        val fork = withTimeout(5000) { vm.uiState.first { it.streamingMessageId != null } }.activeChatId!!
        assertEquals(originalActivity, chats["old"]?.replyActivity)
        assertEquals(null, chats[fork]?.replyActivity)
        vm.onEvent(ChatEvent.CancelGeneration)
        withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertEquals(ReplyOutcome.CANCELLED, reopen(fork).replyTimeline?.outcome)
        val restored = reopen()
        assertEquals(ReplyOutcome.COMPLETE, restored.replyTimeline?.outcome)
        vm.onEvent(ChatEvent.EditMessage("q2", "in place", restored.messagesAfter("q2")))
        withTimeout(5000) { vm.uiState.first { it.streamingMessageId != null } }
        assertEquals(null, chats["old"]?.replyActivity)
        vm.onEvent(ChatEvent.CancelGeneration)
        withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertEquals(ReplyOutcome.CANCELLED, reopen().replyTimeline?.outcome)
    }

    @Test fun thinkingOverrideFollowsRoomAcrossVoiceAndRestorationButNotNewChat() = runBlocking {
        val initial = vm.uiState.value
        assertEquals(null, initial.inferenceSettings.thinkingOverride)
        val override = initial.inferenceSettings.copy(thinkingOverride = ThinkingMode.THINKING)
        vm.onEvent(ChatEvent.UpdateInferenceSettings(override))
        vm.onEvent(ChatEvent.SetVoiceMode(true, sharedRoom = true))
        vm.onEvent(ChatEvent.SendMessage("voice prompt"))
        val done = withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertEquals(ThinkingMode.THINKING, done.thinkingMode)
        assertEquals(ThinkingMode.THINKING, requests.last().thinkingMode)
        assertEquals(ThinkingMode.ANSWER_ONLY, done.defaultThinkingMode)
        assertEquals(ThinkingMode.ANSWER_ONLY, preferences.value.thinkingMode)
        vm.onEvent(ChatEvent.SetVoiceMode(false, sharedRoom = true))
        assertEquals(ThinkingMode.THINKING, reopen().inferenceSettings.thinkingOverride)
        assertEquals(ThinkingMode.THINKING, requests.last().thinkingMode)
        val count = requests.size
        preferences.value = preferences.value.copy(showThinking = false, thinkingMode = ThinkingMode.THINKING)
        val hidden = withTimeout(5000) { vm.uiState.first { !it.showThinking } }
        assertEquals(ThinkingMode.THINKING, hidden.defaultThinkingMode)
        assertEquals(count, requests.size)
        preferences.value = preferences.value.copy(thinkingMode = ThinkingMode.ANSWER_ONLY)
        withTimeout(5000) { vm.uiState.first { it.defaultThinkingMode == ThinkingMode.ANSWER_ONLY } }
        assertEquals(ThinkingMode.THINKING, vm.uiState.value.thinkingMode)
        vm.onEvent(ChatEvent.UpdateInferenceSettings(override.copy(thinkingOverride = null)))
        vm.onEvent(ChatEvent.SendMessage("follow settings"))
        withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertEquals(ThinkingMode.ANSWER_ONLY, requests.last().thinkingMode)
        vm.onEvent(ChatEvent.UpdateInferenceSettings(override))
        withTimeout(5000) { vm.uiState.first { it.contextUsage.usedTokens == (count + 2) * 12 } }
        vm.onEvent(ChatEvent.NewChat)
        assertEquals(null, vm.uiState.value.inferenceSettings.thinkingOverride)
        assertEquals(ThinkingMode.ANSWER_ONLY, vm.uiState.value.thinkingMode)
    }

    @Test fun pendingInferenceSurvivesCreatingTheFirstChatAndReopeningIt() = runBlocking {
        vm.onEvent(ChatEvent.NewChat)
        val settings = InferenceSettings(temperature = 0.25, topK = 10, systemInstruction = "Be brief")
        vm.onEvent(ChatEvent.UpdateInferenceSettings(settings))
        vm.onEvent(ChatEvent.SendMessage("first"))
        val completed = withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertEquals("Be brief", requests.last().systemInstruction)
        assertEquals(10, requests.last().sampler.topK)
        assertEquals(settings, reopen(requireNotNull(completed.activeChatId)).inferenceSettings)
    }

    @Test fun unavailableWebCannotBeOptedIntoFromVoice() = runBlocking {
        vm.onEvent(ChatEvent.SetVoiceMode(active = true, sharedRoom = true))
        preferences.value = preferences.value.copy(webSearchEnabled = false)
        withTimeout(5000) { vm.uiState.first { !it.webSearchAvailable } }
        vm.onEvent(ChatEvent.ToggleWebSearch(true))
        assertFalse(vm.uiState.value.webSearchEnabled)
    }

    @Test fun togglesAndSheetSavesCannotInvalidateAnOngoingTurn() = runBlocking {
        reply = flow { emit(ChatStreamChunk.fromAnswer("start")); awaitCancellation() }
        vm.onEvent(ChatEvent.SendMessage("prompt"))
        val before = withTimeout(5000) { vm.uiState.first { it.messages.last().text == "start" } }
        vm.onEvent(ChatEvent.ToggleWebSearch(true))
        vm.onEvent(ChatEvent.UpdateInferenceSettings(InferenceSettings(temperature = 0.25)))
        assertFalse(vm.uiState.value.webSearchEnabled)
        assertEquals(before.inferenceSettings, vm.uiState.value.inferenceSettings)
        vm.onEvent(ChatEvent.CancelGeneration)
        val stopped = withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertEquals(ReplyOutcome.CANCELLED, stopped.replyTimeline?.outcome)
        assertTrue(stopped.messages.last().isInterrupted)
        assertTrue(reopen().messages.last().isInterrupted)
    }

    @Test fun rapidWebChangesCommitInOrderBeforeImmediateVoiceSend() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val writes = CopyOnWriteArrayList<Boolean>()
        beforeWebWrite = { enabled ->
            if (enabled) {
                started.complete(Unit)
                release.await()
            }
            writes.add(enabled)
        }
        vm.onEvent(ChatEvent.SetVoiceMode(active = true, sharedRoom = true))
        vm.onEvent(ChatEvent.ToggleWebSearch(true))
        withTimeout(5000) { started.await() }
        vm.onEvent(ChatEvent.ToggleWebSearch(false))
        vm.onEvent(ChatEvent.SendMessage("weather today"))
        release.complete(Unit)
        val completed = withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertEquals(listOf(true, false), writes)
        assertEquals(false, chats["old"]?.webSearchEnabled)
        assertTrue(completed.replyTimeline!!.steps.none { it.phase == ReplyPhase.SEARCHING })
        assertEquals("weather today", inputs.single().first)
    }

    @Test fun compactionBlocksSendingWithoutDisablingDraftEditing() {
        val state = vm.uiState.value.copy(isCompacting = true)
        assertTrue(state.isModelReady)
        assertFalse(state.canSend)
        assertFalse(state.canRegenerate("a2"))
    }

    @Test fun emptyRetryRestoresOriginalAndNextSendUsesItOnce() = runBlocking {
        reply = flowOf(ChatStreamChunk(thinking = "incomplete"))
        vm.onEvent(ChatEvent.Regenerate("a2"))
        withTimeout(5000) { vm.uiState.first { it.canSend && it.error != null } }
        assertEquals(original, messages("old"))
        assertEquals("two", vm.uiState.value.messages.last().text)
        reply = flowOf(ChatStreamChunk.fromAnswer("follow up"))
        vm.onEvent(ChatEvent.SendMessage("third"))
        withTimeout(5000) { vm.uiState.first { it.canSend && it.messages.last().text == "follow up" } }
        assertEquals(listOf("second", "two"), requests.last().history.map { it.text })
        assertEquals("third", inputs.last().first)
    }

    @Test fun onlyLatestReplyCanBeRetried() {
        val state = vm.uiState.value
        assertFalse(state.canRegenerate("a1"))
        assertFalse(state.canRegenerate("q2"))
        assertTrue(state.canRegenerate("a2"))
        assertFalse(state.copy(messages = state.messages.dropLast(1)).canRegenerate("a1"))
        assertFalse(state.copy(generation = GenerationState.GENERATING).canRegenerate("a2"))
        vm.onEvent(ChatEvent.Regenerate("a1"))
        assertEquals(GenerationState.IDLE, vm.uiState.value.generation)
        assertTrue(inputs.isEmpty())
    }

    @Test fun inPlaceRequiresTheExactConfirmedSuffixAndInvalidatesOverlappingDigest() = runBlocking {
        val ids = vm.uiState.value.messagesAfter("q1")
        assertEquals(listOf("a1", "q2", "a2"), ids)
        vm.onEvent(ChatEvent.EditMessage("q1", "corrected", ids))
        withTimeout(5000) { vm.uiState.first { it.messages.lastOrNull()?.text == "replacement" && it.canSend } }
        assertEquals(listOf("corrected", "replacement"), messages("old").map { it.content })
        assertEquals(1, chats.size)
        assertEquals(null, chats["old"]?.compactedSummary)
        assertTrue(requests.last().history.isEmpty())
        assertEquals(null, requests.last().priorSummary)
    }

    @Test fun aChatNamedAfterItsFirstQuestionFollowsThatQuestion() = runBlocking {
        chats["old"] = chats.getValue("old").copy(title = "first")
        vm.onEvent(ChatEvent.EditMessage("q1", "corrected", vm.uiState.value.messagesAfter("q1")))
        withTimeout(5000) { vm.uiState.first { it.messages.lastOrNull()?.text == "replacement" && it.canSend } }
        assertEquals("corrected", chats["old"]?.title)
    }

    @Test fun aNameTheUserChoseStaysWhenAQuestionChanges() = runBlocking {
        chats["old"] = chats.getValue("old").copy(title = "My trip")
        vm.onEvent(ChatEvent.EditMessage("q1", "corrected", vm.uiState.value.messagesAfter("q1")))
        withTimeout(5000) { vm.uiState.first { it.messages.lastOrNull()?.text == "replacement" && it.canSend } }
        assertEquals("My trip", chats["old"]?.title)
    }

    @Test fun staleInPlaceConfirmationCannotRemoveDifferentMessages() = runBlocking {
        val ids = vm.uiState.value.messagesAfter("q2")
        rows.remove("a2")
        rows["a3"] = original.last().copy(messageId = "a3")
        vm.onEvent(ChatEvent.EditMessage("q2", "corrected", ids))
        withTimeout(5000) { vm.uiState.first { it.error != null && it.canSend } }
        assertEquals("second", rows["q2"]?.content)
        assertEquals("two", rows["a3"]?.content)
        assertTrue(inputs.isEmpty())
    }

    @Test fun partialRetryFailureDoesNotLoseOriginalAnswer() = runBlocking {
        reply = flow { emit(ChatStreamChunk.fromAnswer("partial")); error("decoder failed") }
        vm.onEvent(ChatEvent.Regenerate("a2"))
        val state = withTimeout(5000) { vm.uiState.first { it.error != null } }
        assertEquals(original, messages("old"))
        assertEquals("two", state.messages.last().text)
        assertEquals("notes", state.messages.last().thinking)
        assertFalse(state.messages.last().isStreaming)
        assertEquals(ReplyOutcome.FAILED, state.replyTimeline?.outcome)
        assertEquals(null, state.replyTimeline?.activePhase)
        val reopened = reopen()
        assertEquals("two", reopened.messages.last().text)
        assertEquals(ReplyOutcome.FAILED, reopened.replyTimeline?.outcome)
        assertEquals(GenerationState.IDLE, state.generation)
    }

    @Test fun cancellingRetryRestoresOriginalRatherThanSavingPartial() = runBlocking {
        reply = flow { emit(ChatStreamChunk.fromAnswer("partial")); awaitCancellation() }
        vm.onEvent(ChatEvent.Regenerate("a2"))
        withTimeout(5000) { vm.uiState.first { it.messages.last().text == "partial" } }
        vm.onEvent(ChatEvent.CancelGeneration)
        withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertEquals(ReplyOutcome.CANCELLED, vm.uiState.value.replyTimeline?.outcome)
        assertEquals(null, vm.uiState.value.replyTimeline?.activePhase)
        assertEquals(original, messages("old"))
        assertEquals("two", vm.uiState.value.messages.last().text)
    }

    @Test fun retryReplacesOnlyTheLatestAnswerAndReplaysThePhotoOnce() = runBlocking {
        vm.onEvent(ChatEvent.Regenerate("a2"))
        withTimeout(5000) { vm.uiState.first { it.messages.last().text == "replacement" && it.canSend } }
        assertEquals(listOf("second" to listOf("photo.jpg")), inputs)
        assertTrue(requests.last().history.isEmpty())
        assertEquals(original.dropLast(1), messages("old").dropLast(1))
        assertEquals("a2", messages("old").last().messageId)
        assertEquals("replacement", messages("old").last().content)
    }

    @Test fun editingDefaultsToNewChatAndPreservesOriginalHistory() = runBlocking {
        vm.onEvent(ChatEvent.EditMessage("q2", "revised question"))
        val state = withTimeout(5000) { vm.uiState.first { it.messages.lastOrNull()?.text == "replacement" && it.canSend } }
        assertEquals(original, messages("old"))
        val id = requireNotNull(state.activeChatId)
        assertNotEquals("old", id)
        assertEquals(id, savedState.get<String>("chatId"))
        assertEquals(listOf("first", "one", "revised question", "replacement"), messages(id).map { it.content })
        assertTrue(messages(id).none { it.messageId in original.map { m -> m.messageId } })
        assertEquals(4, messages(id)[2].tokenCount)
        assertEquals("photo.jpg", messages(id)[2].imagePath)
        assertEquals(listOf("revised question" to listOf("photo.jpg")), inputs)
        assertEquals("earlier", chats[id]?.compactedSummary)
        assertEquals(0.3, chats[id]?.temperature)
        assertEquals(false, chats[id]?.isPinned)
    }

    private fun passage(position: Int, text: String) =
        com.ai.tinymodels.domain.documents.FoundPassage("doc", "Lease.pdf", position, "page:${position + 1}", text)

    @Test fun documentPassagesReachTheModelAndAreCitedWhileTheChatKeepsOnlyTheQuestion() = runBlocking {
        attached["old"] = listOf("doc")
        evidence = com.ai.tinymodels.domain.documents.Evidence(listOf(passage(4, "Notice period: three months.")), whole = false)
        vm.onEvent(ChatEvent.SendMessage("How long is the notice period?"))
        val done = withTimeout(5000) { vm.uiState.first { it.canSend && it.messages.last().text == "replacement" } }
        assertEquals(listOf("How long is the notice period?" to "second"), askedDocuments.toList())
        val prompt = inputs.single().first
        assertTrue(prompt.contains("Notice period: three months.") && prompt.contains("[1] Lease.pdf, page 5"))
        assertTrue(prompt.endsWith("Question: How long is the notice period?"))
        assertEquals("How long is the notice period?", messages("old").last { it.role == "USER" }.content)
        assertEquals(listOf("Lease.pdf"), done.messages.last().webSearchSources.map { it.title })
        // The passages were only needed once. The next turn starts from the saved conversation.
        val before = requests.size
        attached.clear()
        vm.onEvent(ChatEvent.SendMessage("Thanks"))
        withTimeout(5000) { vm.uiState.first { it.canSend && inputs.size == 2 } }
        assertEquals(before + 1, requests.size)
        assertEquals("Thanks", inputs.last().first)
        assertFalse(requests.last().history.any { it.text.contains("Notice period: three") })
    }

    private fun file(id: String) = com.ai.tinymodels.data.documents.LibraryDocument(
        id, "$id.pdf", com.ai.tinymodels.domain.documents.DocumentFormat.PDF, 10, 3, 0, 1)

    private fun roomWithLibrary(id: String, vararg files: String): ChatViewModel {
        every { documents.documents } returns flowOf(files.map(::file))
        return createRoom(id)
    }

    @Test fun aPickedFileWaitsAboveTheMessageBoxAndCanBeRemoved() = runBlocking<Unit> {
        val room = roomWithLibrary("old", "doc")
        room.onEvent(ChatEvent.AttachDocument("doc"))
        withTimeout(5000) { room.uiState.first { it.draftDocuments == listOf(file("doc")) } }
        assertTrue("nothing belongs to the chat before it is sent", attached.isEmpty())
        room.onEvent(ChatEvent.RemoveDraftDocument("doc"))
        withTimeout(5000) { room.uiState.first { it.draftDocuments.isEmpty() } }
    }

    @Test fun aPickedFileIsSentWithThePromptAndLeavesTheMessageBox() = runBlocking {
        attached["old"] = listOf("earlier")
        vm = roomWithLibrary("old", "doc", "earlier")
        withTimeout(5000) { vm.uiState.first { it.isModelReady && it.messages.size == 4 && it.canSend } }
        vm.onEvent(ChatEvent.AttachDocument("doc"))
        evidence = com.ai.tinymodels.domain.documents.Evidence(listOf(passage(0, "Hello.")), whole = true)
        vm.onEvent(ChatEvent.SendMessage("What does it say?"))
        val done = withTimeout(5000) { vm.uiState.first { it.canSend && it.messages.last().text == "replacement" } }
        val prompt = messages("old").last { it.role == "USER" }
        assertEquals(listOf("doc"), sentFiles[prompt.messageId])
        assertEquals("the question is about the file it came with", listOf("doc"), searchedIds.last())
        assertTrue(done.draftDocuments.isEmpty())
        assertEquals(listOf("doc.pdf"), done.replyTimeline?.inputs?.documents)
        // A follow-up without a file can still ask about every file of the chat.
        vm.onEvent(ChatEvent.SendMessage("And then?"))
        withTimeout(5000) { vm.uiState.first { it.canSend && inputs.size == 2 } }
        assertEquals(listOf("earlier", "doc"), searchedIds.last())
    }

    @Test fun aFileAddedBeforeTheFirstMessageBelongsToTheNewChat() = runBlocking {
        val uri = mockk<android.net.Uri>()
        coEvery { documents.add(uri) } returns "doc"
        vm.onEvent(ChatEvent.NewChat)
        vm.onEvent(ChatEvent.AddDocument(uri))
        withTimeout(5000) { vm.uiState.first { !it.readingDocument } }
        evidence = com.ai.tinymodels.domain.documents.Evidence(listOf(passage(0, "Hello.")), whole = true)
        vm.onEvent(ChatEvent.SendMessage("What does it say?"))
        val done = withTimeout(5000) { vm.uiState.first { it.canSend && it.messages.size == 2 } }
        assertEquals(listOf("doc"), attached[done.activeChatId])
        assertTrue(inputs.last().first.contains("complete"))
    }

    @Test fun aFileStaysInTheMessageBoxWhenTheMessageCannotBeSent() = runBlocking {
        vm = roomWithLibrary("old", "doc")
        withTimeout(5000) { vm.uiState.first { it.isModelReady && it.messages.size == 4 && it.canSend } }
        vm.onEvent(ChatEvent.AttachDocument("doc"))
        fixedInputTokens = 4000
        vm.onEvent(ChatEvent.SendMessage("What does it say?"))
        val failed = withTimeout(5000) { vm.uiState.first { it.error != null && it.canSend } }
        assertEquals(listOf(file("doc")), failed.draftDocuments)
        assertTrue(sentFiles.isEmpty())
    }

    @Test fun aSentPromptAndItsFileShowAtOnceWhileTheFileIsStillBeingSearched() = runBlocking {
        vm = roomWithLibrary("old", "doc")
        withTimeout(5000) { vm.uiState.first { it.isModelReady && it.messages.size == 4 && it.canSend } }
        vm.onEvent(ChatEvent.AttachDocument("doc"))
        val searching = CompletableDeferred<Unit>()
        val found = CompletableDeferred<Unit>()
        coEvery { documents.evidence(any(), any(), any(), any()) } coAnswers { searching.complete(Unit); found.await(); null }
        assertTrue(vm.sendFromComposer("What does it say?", null))
        val now = vm.uiState.value
        assertEquals(listOf("What does it say?", ""), now.shownMessages.takeLast(2).map { it.text })
        assertTrue(now.shownMessages.last().isStreaming)
        val shown = now.shownMessages[now.shownMessages.lastIndex - 1]
        assertEquals(listOf(file("doc")), now.documentsOf(shown.id))
        assertTrue("the file has left the message box", now.draftDocuments.isEmpty())
        withTimeout(5000) { searching.await() }
        assertEquals("nothing is saved before the prompt is known to fit", original, messages("old"))
        found.complete(Unit)
        val done = withTimeout(5000) { vm.uiState.first { it.canSend && it.messages.last().text == "replacement" } }
        assertEquals("the same bubble stays", shown.id, messages("old").last { it.role == "USER" }.messageId)
        assertEquals(done.messages, done.shownMessages)
        assertEquals(null, done.returnedDraft)
    }

    @Test fun stoppingBeforeThePromptIsSavedPutsItBackInTheMessageBox() = runBlocking {
        vm = roomWithLibrary("old", "doc")
        withTimeout(5000) { vm.uiState.first { it.isModelReady && it.messages.size == 4 && it.canSend } }
        vm.onEvent(ChatEvent.AttachDocument("doc"))
        val searching = CompletableDeferred<Unit>()
        coEvery { documents.evidence(any(), any(), any(), any()) } coAnswers { searching.complete(Unit); awaitCancellation() }
        vm.sendFromComposer("What does it say?", null)
        withTimeout(5000) { searching.await() }
        vm.onEvent(ChatEvent.CancelGeneration)
        val stopped = withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertEquals("What does it say?", stopped.returnedDraft?.text)
        assertEquals(listOf(file("doc")), stopped.draftDocuments)
        assertEquals(4, stopped.shownMessages.size)
        vm.draftReturned()
        assertEquals(null, vm.uiState.value.returnedDraft)
    }

    @Test fun stoppingTheFirstPromptLeavesNoEmptyChatBehind() = runBlocking {
        vm = roomWithLibrary("new", "doc")
        withTimeout(5000) { vm.uiState.first { it.canSend } }
        vm.onEvent(ChatEvent.AttachDocument("doc"))
        val searching = CompletableDeferred<Unit>()
        coEvery { documents.evidence(any(), any(), any(), any()) } coAnswers { searching.complete(Unit); awaitCancellation() }
        vm.sendFromComposer("What does it say?", null)
        withTimeout(5000) { searching.await() }
        vm.onEvent(ChatEvent.CancelGeneration)
        val stopped = withTimeout(5000) { vm.uiState.first { it.canSend } }
        assertEquals(setOf("old"), chats.keys.toSet())
        assertEquals(null, stopped.activeChatId)
        assertEquals("What does it say?", stopped.returnedDraft?.text)
        coEvery { documents.evidence(any(), any(), any(), any()) } returns null
        vm.sendFromComposer("Try again", null)
        val done = withTimeout(5000) { vm.uiState.first { it.canSend && it.messages.size == 2 } }
        assertEquals("replacement", done.messages.last().text)
        assertEquals(2, chats.size)
    }

    @Test fun leavingWhileAPromptIsPreparedKeepsItInTheChat() = runBlocking {
        val room = roomWithLibrary("new", "doc")
        withTimeout(5000) { room.uiState.first { it.canSend } }
        room.onEvent(ChatEvent.AttachDocument("doc"))
        val searching = CompletableDeferred<Unit>()
        coEvery { documents.evidence(any(), any(), any(), any()) } coAnswers { searching.complete(Unit); awaitCancellation() }
        room.sendFromComposer("What does it say?", null)
        withTimeout(5000) { searching.await() }
        val id = requireNotNull(room.uiState.value.activeChatId)
        close(room)
        withTimeout(5000) { while (sentFiles.isEmpty()) kotlinx.coroutines.delay(10) }
        assertTrue(id in chats.keys)
        val saved = messages(id).single()
        assertEquals("What does it say?", saved.content)
        assertEquals(listOf("doc"), sentFiles[saved.messageId])
    }

    @Test fun aPhotoShowsAtOnceAndComesBackWhenItCannotBeRead() = runBlocking {
        vm.sendFromComposer("What is this?", "content://photo")
        assertEquals("content://photo", vm.uiState.value.shownMessages.let { it[it.lastIndex - 1] }.imagePath)
        val failed = withTimeout(5000) { vm.uiState.first { it.error != null && it.canSend } }
        assertEquals("content://photo", failed.returnedDraft?.imageUri)
        assertEquals(4, failed.shownMessages.size)
        assertEquals(original, messages("old"))
    }

    @Test fun aPromptThatIsNotTakenSaysSo() = runBlocking {
        assertFalse(vm.sendFromComposer("  ", null))
        assertEquals(null, vm.uiState.value.sending)
    }

    @Test fun textTypedWhileWaitingIsKeptWhenAPromptComesBack() {
        val back = com.ai.tinymodels.feature.chat.model.ReturnedDraft("first", null)
        assertEquals("first", back.into(""))
        assertEquals("first", back.into("first"))
        assertEquals("first\nsecond", back.into("second"))
    }

    @Test fun editingShowsThePromptsFilesAndLetsThemChange() = runBlocking {
        sentFiles["q2"] = listOf("doc")
        vm = roomWithLibrary("old", "doc", "next")
        withTimeout(5000) { vm.uiState.first { it.isModelReady && it.canSend && it.messageDocumentIds.isNotEmpty() && it.messages.size == 4 } }
        vm.onEvent(ChatEvent.StartEdit("q2"))
        val open = requireNotNull(vm.uiState.value.promptEdit)
        assertEquals(com.ai.tinymodels.feature.chat.model.PromptFiles("photo.jpg", listOf("doc")), open.files)
        assertEquals(listOf("a2"), open.laterMessages)
        vm.onEvent(ChatEvent.AttachDocument("next", toEdit = true))
        vm.onEvent(ChatEvent.RemoveDraftDocument("doc", fromEdit = true))
        vm.onEvent(ChatEvent.SetEditPhoto(null))
        assertTrue("the message box is not touched", vm.uiState.value.draftDocuments.isEmpty())
        assertEquals(listOf(file("next")), vm.uiState.value.editDocuments)
        vm.onEvent(ChatEvent.EditMessage("q2", "second", listOf("a2"), vm.uiState.value.promptEdit?.files))
        val done = withTimeout(5000) { vm.uiState.first { it.canSend && it.messages.last().text == "replacement" } }
        assertEquals(null, done.promptEdit)
        coVerify { documents.edited("old", "q2", listOf("next"), listOf("a2")) }
        assertEquals("the photo was taken out", null, messages("old").first { it.messageId == "q2" }.imagePath)
        assertEquals(listOf("next"), searchedIds.last())
        assertEquals(emptyList<String>(), inputs.last().second)
    }

    @Test fun regeneratingUsesTheFilesOfThatPrompt() = runBlocking {
        attached["old"] = listOf("doc", "other")
        sentFiles["q2"] = listOf("doc")
        evidence = com.ai.tinymodels.domain.documents.Evidence(listOf(passage(0, "Hello.")), whole = true)
        vm.onEvent(ChatEvent.Regenerate("a2"))
        withTimeout(5000) { vm.uiState.first { it.canSend && it.messages.last().text == "replacement" } }
        assertEquals(listOf("doc"), searchedIds.last())
    }

    @Test fun anUnreadableDocumentIsExplainedAndNothingIsAttached() = runBlocking {
        val uri = mockk<android.net.Uri>()
        coEvery { documents.add(uri) } throws com.ai.tinymodels.domain.documents.UnreadableDocument(
            com.ai.tinymodels.domain.documents.DocumentProblem.PROTECTED)
        vm.onEvent(ChatEvent.AddDocument(uri))
        withTimeout(5000) { vm.uiState.first { !it.readingDocument && it.error != null } }
        assertTrue(attached.isEmpty())
    }

    @Test fun editingIntoANewChatKeepsItsDocuments() = runBlocking {
        attached["old"] = listOf("doc")
        vm.onEvent(ChatEvent.EditMessage("q2", "changed"))
        val done = withTimeout(5000) { vm.uiState.first { it.activeChatId != "old" && it.canSend } }
        val copies = messages(done.activeChatId!!).map { it.messageId }
        coVerify { documents.copied("old", done.activeChatId!!, mapOf("q1" to copies[0], "a1" to copies[1]), copies[2], emptyList()) }
    }

    @Test fun aReplyLanguageIsAskedForInTheInstructionsAndAgainWithEachMessage() = runBlocking {
        val before = requests.size
        preferences.value = AppSettings(replyLanguage = "de")
        withTimeout(5000) { while (requests.size == before) kotlinx.coroutines.delay(10) }
        assertTrue(requests.last().systemInstruction!!.contains("German"))
        withTimeout(5000) { vm.uiState.first { it.canSend } }
        vm.onEvent(ChatEvent.SendMessage("What is rain?"))
        withTimeout(5000) { vm.uiState.first { it.canSend && inputs.isNotEmpty() } }
        assertTrue(inputs.last().first.startsWith("What is rain?"))
        assertTrue(inputs.last().first.contains("German"))
        assertEquals("What is rain?", messages("old").last { it.role == "USER" }.content)
    }

    @Test fun theVoiceToneOnlyAppliesWhileSpeaking() = runBlocking {
        preferences.value = AppSettings(voice = com.ai.tinymodels.domain.voice.VoicePreferences(
            tone = com.ai.tinymodels.domain.voice.VoiceTone.CALM))
        withTimeout(5000) { vm.uiState.first { it.voiceTone == com.ai.tinymodels.domain.voice.VoiceTone.CALM } }
        assertFalse(requests.last().systemInstruction.orEmpty().contains("calm"))
        val before = requests.size
        vm.onEvent(ChatEvent.SetVoiceMode(active = true, sharedRoom = true))
        withTimeout(5000) { while (requests.size == before) kotlinx.coroutines.delay(10) }
        assertTrue(requests.last().systemInstruction!!.contains("calm"))
    }
}
