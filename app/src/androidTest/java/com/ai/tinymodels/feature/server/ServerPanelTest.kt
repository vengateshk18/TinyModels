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
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ServerPanelTest {
    @get:Rule val compose = createComposeRule()
    private val first = modelFile("first.gguf")
    private val selected = modelFile("selected.gguf")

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
                        onStart = { model, access, _ -> started += model to access },
                        internetEnabled = true,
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

    @Test fun sharedModelPickerSelectsTheExactFileWithinOneRepository() {
        val started = mutableListOf<ServerModel>()
        compose.setContent {
            MaterialTheme {
                ServerPanel(
                    models = listOf(first, selected),
                    state = ServerState.Idle,
                    waiting = false,
                    wifiDenied = false,
                    onBack = {}, onBrowseModels = {}, onStop = {},
                    onStart = { model, _, _ -> started += model }
                )
            }
        }
        with(compose) {
            onNodeWithTag("server-access-INTERNET").assertDoesNotExist()
            val change = onNodeWithTag("server-model").performScrollTo()
            val details = onNodeWithTag("server-model-details").fetchSemanticsNode().boundsInRoot
            assertTrue(details.height > 0 && details.bottom <= change.fetchSemanticsNode().boundsInRoot.top)
            change.performClick()
            onNodeWithText("selected.gguf", substring = true).performClick()
            onNodeWithTag("server-start").performClick()
            runOnIdle { assertEquals(listOf(selected), started) }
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
    @Test fun switchingKeepsStopAndAddressAndAllowsExplicitRecoveryAfterReentry() {
        val route = mutableStateOf(
            ServerRouteSnapshot(null, ServerTurnSource.API, 1,
                ServerModelTransition.Loading(selected, ServerSwitchOrigin.API))
        )
        val entered = mutableStateOf(true)
        val retried = mutableListOf<ServerModel>()
        val running = ServerState.Running("http://127.0.0.1:4040/v1", "", "not-a-real-key", ServerAccess.PHONE)
        compose.setContent {
            MaterialTheme(colorScheme = androidx.compose.material3.darkColorScheme()) {
                if (entered.value) {
                    Box(Modifier.width(320.dp)) {
                        ServerPanel(
                            models = listOf(first, selected), state = running,
                            route = route.value, waiting = false, wifiDenied = false,
                            onBack = {}, onBrowseModels = {}, onStop = {}, onStart = { _, _, _ -> },
                            onSwitch = { retried += it; ServerSwitchOutcome.LoadFailed(it) },
                        )
                    }
                }
            }
        }
        with(compose) {
            onNodeWithTag("server-model").assertIsNotEnabled()
            onNodeWithTag("server-model-progress").assertExists()
            onNodeWithText(running.baseUrl).performScrollTo().assertExists()
            onNodeWithTag("server-stop").assertIsEnabled()
            runOnIdle { entered.value = false }
            runOnIdle {
                route.value = route.value.copy(active = null, waiting = 0,
                    transition = ServerModelTransition.Failed(selected, ServerSwitchOrigin.API))
                entered.value = true
            }
            onNodeWithTag("server-retry-model").performScrollTo().assertIsEnabled().performClick()
            runOnIdle { assertEquals(listOf(selected), retried) }
        }
    }

    @Test fun noModelsPutsBrowseInPinnedActionAndKeepsGuideReachable() {
        var browsed = false
        var guideOpened = false
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(320.dp)) {
                    ServerPanel(
                        models = emptyList(), state = ServerState.Idle, waiting = false, wifiDenied = false,
                        onBack = {}, onBrowseModels = { browsed = true }, onStop = {},
                        onStart = { _, _, _ -> error("Do not start without a model") },
                        onOpenGuide = { guideOpened = true },
                    )
                }
            }
        }
        with(compose) {
            onNodeWithTag("server-layout-compact").assertExists()
            onNodeWithTag("server-status-hero").assertExists()
            onNodeWithTag("server-start").assertDoesNotExist()
            onNodeWithTag("server-browse").assertIsEnabled().performClick()
            onNodeWithTag("server-open-guide").performScrollTo().performClick()
            runOnIdle { assertTrue(browsed && guideOpened) }
        }
    }

    @Test fun openingConnectionKeepsTheStopControlAndAnnouncesOnlyTheStatusProgress() {
        compose.setContent {
            MaterialTheme {
                ServerPanel(
                    models = listOf(first), state = ServerState.Connecting, startupModel = first,
                    waiting = false, wifiDenied = false, onBack = {}, onBrowseModels = {}, onStop = {},
                    onStart = { _, _, _ -> error("Do not start while connecting") },
                )
            }
        }
        with(compose) {
            onNodeWithTag("server-status-hero").assertExists()
            assertEquals(
                androidx.compose.ui.semantics.ProgressBarRangeInfo.Indeterminate,
                onNodeWithTag("server-status-progress").fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo],
            )
            onNodeWithTag("server-model-progress").assertDoesNotExist()
            onNodeWithTag("server-stop").assertIsEnabled()
        }
    }

    private fun modelFile(name: String) = ServerModel(
        file = DownloadedModelFile(
            modelId = "repo/Collection",
            fileName = name,
            status = FileDownloadStatus.DOWNLOADED,
            sizeBytes = 8_000,
            localPath = "/models",
            error = null,
            format = ModelFormat.GGUF
        ),
        path = "/models/$name"
    )

}
