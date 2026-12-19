package com.ai.tinymodels.feature.imagegen

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedModelDownloadFileCardTest {
    @Test fun onlySettingsOwnsTheImageImportEntryAndGalleryDetailCanSave() {
        val root = File("src/main/java/com/ai/tinymodels/feature")
        val cards = File(root, "imagegen/ImageStudioModels.kt").readText()
        assertTrue("File cards must not repeat an Import action", "onClick = pick" !in cards)
        assertTrue("Gallery detail needs its own save action",
            "onClick = onSave" in File(root, "imagegen/ImageDetailScreen.kt").readText())
    }

    @Test fun modelDetailsUsesTheReusableFileCardAndSharedTransferActions() {
        val source = File("src/main/java/com/ai/tinymodels/feature/models/screens/ModelDetailsScreen.kt").readText()
        assertTrue("Model Details must call the shared card", "ModelDownloadFileCard(" in source.substringBefore("internal fun ModelDownloadFileCard("))
        val body = source.substringAfter("internal fun ModelDownloadFileCard(").substringBefore("private fun FileTagChip(")
        assertTrue("Keep verification an explicit stage rather than presenting it as downloaded", "if (verificationLabel != null)" in body)
        assertTrue("Keep the original transfer actions for model files", "FileActionArea(" in body)
        assertTrue("Allow an external file source without an in-app download action", "else if (showDownloadControls)" in body)
    }
    @Test fun studioAndModelDetailsUseTheSameOuterFilesSection() {
        val root = File("src/main/java/com/ai/tinymodels/feature")
        val details = File(root, "models/screens/ModelDetailsScreen.kt").readText()
        val studio = File(root, "imagegen/ImageStudioModels.kt").readText()
        assertTrue(details.substringAfter("private fun InteractiveFilesCard(")
            .substringBefore("internal fun ModelDownloadFileCard(").contains("ModelDownloadFilesSection {"))
        assertTrue(studio.contains("ModelDownloadFilesSection {"))
        assertTrue(studio.contains("ModelDownloadFileCard("))
    }
}
