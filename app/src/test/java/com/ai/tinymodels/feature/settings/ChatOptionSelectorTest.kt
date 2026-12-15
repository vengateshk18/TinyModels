package com.ai.tinymodels.feature.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatOptionSelectorTest {
    private val settings = File("src/main/java/com/ai/tinymodels/feature/settings")

    @Test fun bothScreensExposeAllTheOptionsAndTheirExplanations() {
        val screen = settings.resolve("ChatPreferencesScreen.kt").readText()
        assertEquals(2, Regex("ChatOptionSelector\\(").findAll(screen).count())
        for (key in listOf(
            "search_off_help", "search_needed_help", "search_always_help",
            "backend_auto_help", "backend_cpu_help", "backend_gpu_help"
        )) assertTrue("Missing explanation for $key", "R.string.settings_chat_$key" in screen)
    }

    @Test fun compactAndLargeTextLayoutsStackInsteadOfClippingLabels() {
        assertEquals(false, showChatOptionsSideBySide(widthDp = 360f, textScale = 1f))
        assertEquals(true, showChatOptionsSideBySide(widthDp = 648f, textScale = 1.3f))
        assertEquals(false, showChatOptionsSideBySide(widthDp = 648f, textScale = 1.8f))
        assertEquals(false, showChatOptionsSideBySide(widthDp = 520f, textScale = .85f))
    }

    @Test fun selectorHasOneAccessibleTargetPerOption() {
        val selector = settings.resolve("ChatOptionSelector.kt")
        assertTrue("Missing adaptive selector", selector.isFile)
        val source = selector.readText()
        assertTrue("A selector must announce the mutually exclusive choices", "selectableGroup()" in source)
        assertTrue("Each card is a single radio target", "role = Role.RadioButton" in source)
        assertTrue("The recommended option needs a label, not just color", "R.string.settings_chat_recommended" in source)
    }
}
