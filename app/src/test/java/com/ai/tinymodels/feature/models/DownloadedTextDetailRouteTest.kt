package com.ai.tinymodels.feature.models

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** The model checks have VM tests; this contract keeps the actual screen wired through them. */
class DownloadedTextDetailRouteTest {
    @Test fun `downloaded file opens chat through on disk validation`() {
        val relative = "src/main/java/com/ai/tinymodels/feature/models/screens/DownloadedFileDetailScreen.kt"
        val source = sequenceOf(File(relative), File("app", relative)).first { it.isFile }.readText()
        assertTrue(
            "Downloaded detail must not navigate straight past the view model's missing-file check",
            "viewModel.onStartChat(onStartChat)" in source
        )
    }
}
