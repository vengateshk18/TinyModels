package com.ai.tinymodels.feature.server

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ServerGuideUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun referenceTabsCopyPlaceholderAndFullProgramAndReturnToServer() {
        val copied = mutableListOf<String>()
        var back = false
        var openClient = false
        compose.setContent {
            MaterialTheme {
                ServerGuideScreen(
                    onBack = { back = true }, baseUrl = "http://127.0.0.1:4040/v1",
                    modelId = "sample", onCopy = { copied += it }, access = ServerAccess.WIFI,
                    onOpenClientSetup = { openClient = true },
                )
            }
        }
        with(compose) {
            waitUntil(10000) { onAllNodesWithTag("guide-copy-first").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithTag("guide-copy-first").performScrollTo().performClick()
            runOnIdle { assertTrue(copied.last().contains("\$TINYMODELS_API_KEY")) }
            onNodeWithText(copied.last(), useUnmergedTree = true).assertExists()
            onNodeWithTag("guide-confirm-first", useUnmergedTree = true).assertExists()
            onNodeWithTag("guide-open-client-setup").performScrollTo().performClick()
            runOnIdle { assertTrue(openClient) }
            onNodeWithTag("guide-tab-api").performClick()
            onNodeWithTag("guide-language-node").performScrollTo().performClick().assertIsSelected()
            onNodeWithTag("guide-stream").performScrollTo().performClick().assertIsSelected()
            onNodeWithTag("guide-copy-request").performScrollTo().performClick()
            runOnIdle { assertTrue(copied.last().endsWith("node client.mjs stream")) }
            onNodeWithTag("guide-disclosure-program").performScrollTo().performClick()
            onNodeWithTag("guide-copy-program").performScrollTo().performClick()
            runOnIdle {
                assertTrue(copied.last().contains("node:readline"))
                assertTrue(copied.last().contains("process.env.TINYMODELS_API_KEY"))
            }
            onNodeWithTag("guide-endpoint-menu").performScrollTo().performClick()
            onNodeWithTag("guide-endpoint-get-model").performClick()
            onNodeWithTag("guide-title-get-model", useUnmergedTree = true).assertExists()
            onNodeWithTag("guide-stream").assertDoesNotExist()
            onNodeWithTag("guide-tab-help").performClick()
            onNodeWithTag("guide-tab-api").performClick()
            onNodeWithTag("guide-language-node").assertIsSelected()
            onNodeWithTag("guide-title-get-model", useUnmergedTree = true).assertExists()
            onNodeWithTag("guide-back").performClick()
            runOnIdle { assertTrue(back) }
        }
    }

    @Test fun helpAtLargeTextUsesStackAndOnlyTestsWhileServerIsAvailable() {
        val base = mutableStateOf<String?>("http://127.0.0.1:4040/v1")
        var checks = 0
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density,2f)) {
                MaterialTheme {
                    ServerGuideScreen(onBack={},baseUrl=base.value,modelId="sample",testConnection={
                        checks += 1
                        true
                    })
                }
            }
        }
        with(compose) {
            waitUntil(10000) { onAllNodesWithTag("guide-layout-stack").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithTag("guide-tab-help").performClick()
            onNodeWithTag("guide-test-connection").performScrollTo().performClick()
            onNodeWithTag("guide-test-result").assertExists()
            runOnIdle { assertEquals(1, checks); base.value=null }
            onNodeWithTag("guide-test-connection").assertDoesNotExist()
            onNodeWithTag("guide-disclosure-401").performScrollTo().performClick()
            onNodeWithTag("guide-disclosure-503").performScrollTo().performClick()
        }
    }
}
