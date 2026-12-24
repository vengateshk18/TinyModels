package com.ai.tinymodels.feature.imagegen

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.ai.tinymodels.R
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ImageDownloadConsentSheetTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val choice = ImageModelCatalog.downloadChoices(8192).first { it.manifest.id == ImageModelCatalog.LCM_ID }

    @Test fun readingTermsDoesNotAgreeAndBackReturnsToTheSummary() {
        var acceptances = 0
        compose.setContent {
            MaterialTheme {
                var open by remember { mutableStateOf(true) }
                if (open) ImageDownloadConsentSheet(choice, "1.8 GB", onDismiss = { open = false }) {
                    acceptances++
                    open = false
                }
            }
        }

        val agreement = context.getString(R.string.image_studio_accept_download)
        val firstLicense = choice.license.documents.first()
        val licenseRow = compose.onNode(
            hasText(firstLicense.name) and hasClickAction() and
                SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        )
        val downloadBounds = compose.onNodeWithText(agreement).performScrollTo().getUnclippedBoundsInRoot()
        val rowBounds = licenseRow.performScrollTo().getUnclippedBoundsInRoot()
        assertEquals("License opens from the entire row", downloadBounds.right - downloadBounds.left, rowBounds.right - rowBounds.left)
        assertTrue("License row is comfortably tappable", rowBounds.bottom - rowBounds.top >= 60.dp)
        licenseRow.performClick()
        compose.onNodeWithText(agreement).assertDoesNotExist()
        val firstLine = context.assets.open(firstLicense.assetPath).bufferedReader().use { reader ->
            reader.lineSequence().first { it.isNotBlank() }.trim()
        }
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText(firstLine, substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.runOnIdle { assertEquals(0, acceptances) }
        compose.onNodeWithText(context.getString(R.string.common_back)).performClick()
        compose.onNodeWithText(agreement).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, acceptances) }
    }

    @Test fun cancelDoesNotAgree() {
        var acceptances = 0
        compose.setContent {
            MaterialTheme {
                var open by remember { mutableStateOf(true) }
                if (open) ImageDownloadConsentSheet(choice, "1.8 GB", onDismiss = { open = false }) {
                    acceptances++
                    open = false
                }
            }
        }

        compose.onNodeWithText(context.getString(R.string.common_cancel)).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.image_studio_accept_download)).assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, acceptances) }
    }
}
