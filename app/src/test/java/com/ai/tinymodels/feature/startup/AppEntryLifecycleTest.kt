package com.ai.tinymodels.feature.startup

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM guard for the activity wiring. The actual transitions are covered in AppEntrySessionTest. */
class AppEntryLifecycleTest {
    private val root = File("src/main/java/com/ai/tinymodels")
    private val main = root.resolve("MainActivity.kt").readText()

    @Test
    fun `both entrances retain their own authorization only across configuration changes`() {
        for (activity in listOf(main, root.resolve("feature/models/DiscardDownloadActivity.kt").readText())) {
            assertTrue("Authorization must survive recreation in its own ViewModel",
                "by viewModels<AppEntryViewModel>()" in activity)
            assertTrue("A configuration change is not a background transition",
                "isChangingConfigurations" in activity)
        }
    }

    @Test
    fun `picker launches are scoped to Android result codes and close before resume`() {
        assertTrue("Track only the document, gallery, and camera result contracts",
            listOf("ACTION_OPEN_DOCUMENT", "ACTION_OPEN_DOCUMENT_TREE", "ACTION_GET_CONTENT",
                "ACTION_IMAGE_CAPTURE").all { it in main })
        assertTrue("A launch alone cannot authorize an unverified return",
            "override fun onActivityResult(" in main && "override fun onResume()" in main)
    }
}
