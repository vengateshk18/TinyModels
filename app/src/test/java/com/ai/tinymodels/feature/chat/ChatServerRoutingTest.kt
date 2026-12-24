package com.ai.tinymodels.feature.chat

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatServerRoutingTest {
    private fun source(path: String) = File("src/main/java/com/ai/tinymodels/feature/chat", path).readText()

    @Test fun `all three composer surfaces close their picker under server ownership`() {
        for (file in listOf("ChatRoomScreen.kt", "ChatScreen.kt", "voice/VoiceModeScreen.kt")) {
            assertTrue(file, "showModelPicker && !uiState.serverControlsModel" in source(file))
        }
        val selection = source("ChatViewModel.kt").substringAfter("private fun selectModel(")
        assertTrue(selection.indexOf("if (serverControlsModel()) return") in 0 until selection.indexOf("viewModelScope.launch"))
    }

    @Test fun `a shared turn binds its exact file before mutating chat history`() {
        val vm = source("ChatViewModel.kt")
        val turn = vm.substringAfter("private fun launchTurn(").substringBefore("private fun inputBudgetFor")
        assertTrue("Both chat and voice enter shared dispatcher", listOf("ServerTurnSource.VOICE", "ServerTurnSource.CHAT", "ServerDispatch.local").all { it in turn })
        val lease = turn.substringAfter("ServerDispatch.local", "")
        assertTrue("Resolve at dispatch, not at enqueue", lease.indexOf("bindServerModel(") in 0 until lease.indexOf("block()"))
        assertTrue("Exact variant, not just parent model", "File(model.path)" in vm.substringAfter("private suspend fun bindServerModel("))
        val send = vm.substringAfter("private fun sendMessage(").substringBefore("private suspend fun copyPickedImage(")
        assertTrue("Validate the actual dispatched model before writing the first row", send.indexOf("!modelManager.isVisionModelLoaded") in (send.indexOf("launchTurn {") + 1) until send.indexOf("chatRepository.createChat("))
    }
}
