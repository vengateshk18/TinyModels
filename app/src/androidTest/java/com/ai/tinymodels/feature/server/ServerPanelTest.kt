package com.ai.tinymodels.feature.server

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ServerPanelTest {
    @get:Rule val compose = createComposeRule()
    private val first = ServerModel("first", "First", "/models/first.gguf")
    private val selected = ServerModel("selected", "Selected", "/models/selected.gguf")

    @Test fun shortcutSelectsExactModelAndCannotAccidentallyStartAnInternetSession() {
        val started = mutableListOf<Pair<ServerModel, ServerAccess>>()
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(320.dp)) {
                    ServerPanel(
                        models = listOf(first, selected),
                        preferredPath = selected.path,
                        state = ServerState.Idle,
                        waiting = false,
                        wifiDenied = false,
                        onBack = {}, onBrowseModels = {}, onStop = {},
                        onStart = { model, access, _ -> started += model to access }
                    )
                }
            }
        }
        with(compose) {
            onNodeWithTag("server-start").assertIsEnabled().performClick()
            runOnIdle { assertEquals(listOf(selected to ServerAccess.PHONE), started) }
            onNodeWithTag("server-access-INTERNET").performScrollTo().performClick()
            onNodeWithTag("server-start").assertIsNotEnabled()
            val field = onNodeWithTag("server-relay")
            field.performScrollTo().performTextInput("http://example.org")
            val semantics = field.fetchSemanticsNode().config
            assertTrue(semantics[SemanticsProperties.InputText].text.all { it == '•' })
            assertTrue(semantics[SemanticsProperties.EditableText].text.all { it == '•' })
            onNodeWithTag("server-start").assertIsNotEnabled()
        }
    }

    @Test fun aRunningServerKeepsTheKeyMaskedAndStopVisible() {
        val key = "not-a-real-key"
        val state = mutableStateOf<ServerState>(
            ServerState.Running("http://127.0.0.1:4040/v1", "selected", key, ServerAccess.PHONE)
        )
        compose.setContent {
            MaterialTheme {
                ServerPanel(
                    models = emptyList(), state = state.value, waiting = false, wifiDenied = false,
                    onBack = {}, onBrowseModels = {}, onStop = { state.value = ServerState.Stopping },
                    onStart = { _, _, _ -> error("Should not start twice") }
                )
            }
        }
        with(compose) {
            onNodeWithTag("server-setup").performScrollTo().performClick()
            onNodeWithTag("server-reveal-key").assertExists()
            onNodeWithText(key).assertDoesNotExist()
            onNodeWithTag("server-stop").assertIsEnabled().performClick().assertIsNotEnabled()
            onNodeWithTag("server-reveal-key").assertDoesNotExist()
        }
    }
}
