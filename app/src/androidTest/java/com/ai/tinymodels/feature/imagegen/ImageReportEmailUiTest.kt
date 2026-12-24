package com.ai.tinymodels.feature.imagegen

import android.content.Intent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.ai.tinymodels.core.common.TinyConstants
import com.ai.tinymodels.core.common.supportEmailIntent
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ImageReportEmailUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun emailIntentContainsOnlySupportRecipientAndSubject() {
        val intent = supportEmailIntent("TinyModels image content report")
        assertEquals(Intent.ACTION_SENDTO, intent.action)
        assertEquals("mailto", intent.data?.scheme)
        assertEquals(TinyConstants.SUPPORT_EMAIL, intent.data?.schemeSpecificPart)
        assertEquals(setOf(Intent.EXTRA_SUBJECT), intent.extras?.keySet())
        assertEquals("TinyModels image content report", intent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertNull(intent.clipData)
        assertEquals(0, intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    @Test fun previewOpensEmailOnTheFirstTapAndNeverShowsAReceipt() {
        val subjects = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                ImageReportButton(modelId = "/private/not-a-public-model",
                    openEmailComposer = { subject ->
                        subjects.add(subject)
                        subjects.size > 1
                    })
            }
        }
        compose.runOnIdle { assertTrue(subjects.isEmpty()) }
        compose.onNodeWithTag("image-report-open").performClick()
        compose.runOnIdle { assertEquals(1, subjects.size) }
        compose.onNodeWithTag("image-report-email-unavailable").assertExists()
        compose.onNodeWithTag("image-report-email").assertDoesNotExist()
        compose.onNodeWithTag("image-report-confirm").assertDoesNotExist()
        compose.onNodeWithTag("image-report-open").performClick()
        compose.onNodeWithTag("image-report-email-unavailable").assertDoesNotExist()
        compose.onNodeWithTag("image-report-received").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(2, subjects.size)
            assertTrue(subjects.all { it.isNotBlank() && !it.contains("/private/") })
        }
    }

    @Test fun configuredDeliveryFailureRevealsFallbackWithoutOpeningEmail() {
        val transport = ImageReportTransport { false }
        var composerOpened = false
        compose.setContent {
            MaterialTheme {
                ImageReportButton(modelId = "example", transport = transport,
                    openEmailComposer = { composerOpened = true; true })
            }
        }
        compose.onNodeWithTag("image-report-open").performClick()
        compose.onNodeWithTag("image-report-email").assertDoesNotExist()
        compose.onNodeWithTag("image-report-category-other").performScrollTo().performClick()
        compose.onNodeWithTag("image-report-confirm").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("image-report-email").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("image-report-received").assertDoesNotExist()
        compose.runOnIdle { assertFalse(composerOpened) }
    }

    @Test fun inAppConfirmationWaitsForTheTransportAcknowledgment() {
        val queued = CompletableDeferred<ImageContentReport>()
        val ack = CompletableDeferred<Boolean>()
        compose.setContent {
            MaterialTheme {
                ImageReportButton(modelId = "unlisted-local-model", transport = ImageReportTransport { report ->
                    queued.complete(report)
                    ack.await()
                })
            }
        }
        compose.onNodeWithTag("image-report-open").performClick()
        compose.onNodeWithTag("image-report-category-other").performScrollTo().performClick()
        compose.onNodeWithTag("image-report-confirm").performClick()
        compose.waitUntil(10_000) { queued.isCompleted }
        compose.onNodeWithTag("image-report-received").assertDoesNotExist()
        ack.complete(true)
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("image-report-received").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("image-report-email").assertDoesNotExist()
    }
}
