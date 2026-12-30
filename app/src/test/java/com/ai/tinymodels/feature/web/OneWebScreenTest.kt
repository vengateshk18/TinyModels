package com.ai.tinymodels.feature.web

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every web page opens in one screen; nothing else may start a browser or draw a page. */
class OneWebScreenTest {
    private val root = File("src/main/java/com/ai/tinymodels")
    private fun users(pattern: String) = root.walkTopDown().filter { it.extension == "kt" && Regex(pattern).containsMatchIn(it.readText()) }.map { it.name }.toSet()

    @Test fun `only the web screen draws web pages`() = assertEquals(setOf("DeepLinkScreen.kt"), users("""\bWebView\(|webkit\.WebView\b"""))

    @Test fun `only the link opener leaves the app`() = assertEquals(setOf("LinkOpener.kt"), users("""\bACTION_VIEW\b"""))

    @Test fun `screens ask the link opener and not Android`() = assertEquals(setOf("TinyModelsApp.kt"), users("""\bLocalUriHandler\b"""))

    @Test fun `the opener covers every screen and stray links`() {
        val app = root.resolve("feature/navigation/TinyModelsApp.kt").readText()
        assertTrue(app.contains("LocalLinkOpener provides") && app.contains("LocalUriHandler provides"))
        assertTrue(app.contains("composable(Routes.DEEP_LINK"))
    }
}
