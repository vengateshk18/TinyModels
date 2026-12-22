package com.ai.tinymodels.feature.models.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFormat
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DownloadedTextDetailInteractionsTest {
    @get:Rule val compose = createComposeRule()

    private fun text(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun show(name: String, imported: Boolean, events: MutableList<String>) {
        val file = DownloadedModelFile("demo/model", name, FileDownloadStatus.DOWNLOADED, 512,
            "/models/demo", null, imported, ModelFormat.GGUF)
        compose.setContent {
            MaterialTheme {
                FileDetailContent(file, false, null, false, false, null, false,
                    onStartChat = { events += "chat" },
                    onServeModel = { events += it },
                    onExport = { events += "pick folder" },
                    onClearLoadError = {},
                    adContent = {}, // UI tests never request an ad.
                )
            }
        }
    }

    @Test fun importedWeightsExposeChatDetailsAndSeparateFileActions() {
        val events = mutableListOf<String>()
        show("variants/demo.gguf", true, events)
        compose.onNodeWithText(text(R.string.downloaded_models_imported_badge)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.downloaded_file_start_chat)).performScrollTo().performClick()
        compose.onNodeWithText("/models/demo").assertDoesNotExist()
        compose.onNodeWithText(text(R.string.downloaded_detail_location)).performScrollTo().performClick()
        compose.onNodeWithText("/models/demo").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(text(R.string.server_serve_model)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.downloaded_file_export)).performScrollTo().performClick()
        // Delete is an app bar action of the screen, so the content never offers it.
        compose.onNodeWithText(text(R.string.downloaded_file_delete)).assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("chat", "/models/demo/demo.gguf", "pick folder"), events) }
    }

    @Test fun projectorKeepsExportButNeverLaunchesChatOrServer() {
        val events = mutableListOf<String>()
        show("mmproj.gguf", false, events)
        compose.onNodeWithText(text(R.string.downloaded_file_projector_title)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.downloaded_models_imported_badge)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.downloaded_file_start_chat)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.server_serve_model)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.downloaded_file_export)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("pick folder"), events) }
    }
}
