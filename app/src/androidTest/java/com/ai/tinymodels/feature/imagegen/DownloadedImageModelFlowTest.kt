package com.ai.tinymodels.feature.imagegen

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.ai.tinymodels.R
import com.ai.tinymodels.core.imagegen.ImageModel
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DownloadedImageModelFlowTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun importedImageWithoutTextModelsOpensDetailsAndExposesBothActions() {
        val manifest = ImageModelCatalog.entries.first { it.id == ImageModelCatalog.SDXS_ID }
        val model = ImageModel(manifest, addedAtMillis = 1L, isImported = true)
        var selected by mutableStateOf<String?>(null)
        var generatedWith: String? = null
        var exportClicks = 0
        compose.setContent {
            MaterialTheme {
                if (selected == null) {
                    DownloadedImageModelsSection(
                        installed = listOf(model),
                        transfers = emptyList(),
                        loadFailed = false,
                        onManage = null,
                        onImageModelClick = { selected = it },
                    )
                } else {
                    DownloadedImageModelDetailContent(
                        model = model,
                        exporting = false,
                        deleting = false,
                        removalFailed = false,
                        onGenerate = { generatedWith = selected },
                        onExport = { exportClicks++ },
                        onCancelExport = {},
                        onDelete = {},
                    )
                }
            }
        }

        val imported = context.getString(R.string.downloaded_models_imported_badge)
        compose.onNodeWithText(imported).assertIsDisplayed()
        compose.onNodeWithText(context.getString(manifest.displayNameRes)).performClick()
        compose.onNodeWithText(imported).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.image_downloads_use)).performClick()
        compose.onNodeWithText(context.getString(R.string.image_model_export)).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(model.id, generatedWith)
            assertEquals(1, exportClicks)
        }
    }
}
