package com.ai.tinymodels.feature.models.screens

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Delete is an app bar action on both downloaded model pages, never a button inside the page. */
class DownloadedDetailDeleteWiringTest {
    private fun source(path: String) = File("src/main/java/com/ai/tinymodels/$path").readText()

    @Test fun textModelDeletesFromTheAppBarOnly() = check("feature/models/screens/DownloadedFileDetailScreen.kt", "FileDetailContent")

    @Test fun imageModelDeletesFromTheAppBarOnly() =
        check("feature/imagegen/DownloadedImageModelDetailScreen.kt", "DownloadedImageModelDetailContent")

    private fun check(path: String, contentFunction: String) {
        val screen = source(path)
        val appBar = screen.substringAfter("TopAppBar(").substringBefore("snackbarHost")
        assertTrue("The app bar needs a delete action", "R.string.downloaded_detail_delete" in appBar)
        val content = screen.substringAfter("fun $contentFunction(")
        assertFalse("The page itself must not offer delete", "onDelete" in content || "R.string.downloaded_file_delete" in content)
    }
}
