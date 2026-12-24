package com.ai.tinymodels.feature.home

import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.home.model.HomeUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FirstTimeHomeImageStudioTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun imageStudioIsImmediatelyTappableWithoutADownloadInACompactViewport() {
        var studioOpens = 0
        showFirstTimeHome { studioOpens++ }

        compose.onNodeWithText(context.getString(R.string.image_entry_studio))
            .assertIsDisplayed()
            .performClick()
        compose.runOnIdle { assertEquals(1, studioOpens) }
    }

    @Test
    fun noImageStudioCardWhenTheEntryIsDisabled() {
        showFirstTimeHome(onCreateImage = null)

        compose.onNodeWithText(context.getString(R.string.image_entry_studio)).assertDoesNotExist()
    }

    private fun showFirstTimeHome(onCreateImage: (() -> Unit)?) {
        val state = HomeUiState.FirstTime(
            device = DeviceInfoState(),
            recommended = null,
            freeStorageBytes = 0,
            modelOptions = listOf(ModelOption(RecommendedModels.LIQUID_230M, ModelFit.NEEDS_RAM)),
        )
        compose.setContent {
            MaterialTheme {
                FirstTimeHome(
                    state = state,
                    downloadModel = null,
                    download = null,
                    onDownload = {},
                    onPauseDownload = {},
                    onResumeDownload = {},
                    onCancelDownload = {},
                    onOpenModelPage = {},
                    onOpenSettings = {},
                    onBrowseModels = {},
                    onImportModel = {},
                    onCreateImage = onCreateImage,
                    modifier = Modifier.size(width = 340.dp, height = 280.dp).clipToBounds(),
                )
            }
        }
    }
}
