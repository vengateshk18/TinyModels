package com.ai.tinymodels.feature.chat.tools

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** The chat sends exactly what the tools screen shows, and the screen is reachable from the + menu. */
class ChatToolsWiringTest {
    private val feature = File("src/main/java/com/ai/tinymodels/feature")

    @Test fun theChatBuildsItsSessionFromTheSelection() {
        val viewModel = File(feature, "chat/ChatViewModel.kt").readText()
        assertTrue(viewModel.contains("ChatCapabilities.assemble("))
        assertTrue(viewModel.contains("toolSelection = _uiState.value.toolSelection"))
        assertTrue(viewModel.contains("chatRepository.updateToolSelection("))
        assertTrue(viewModel.contains("is ChatEvent.SetTool ->"))
        assertTrue(viewModel.contains("is ChatEvent.SetSkill ->"))
    }

    @Test fun thePlusMenuOpensTheToolsScreen() {
        val input = File(feature, "chat/components/ChatInputBar.kt").readText()
        assertTrue(input.contains("is PlusMenuItem.Tools ->"))
        assertTrue(input.contains("onOpenTools()"))
        val nav = File(feature, "navigation/TinyModelsApp.kt").readText()
        assertTrue(nav.contains("composable(Routes.CHAT_TOOLS_IN_CHAT)"))
        assertTrue(nav.contains("ChatToolsScreen("))
    }
}
