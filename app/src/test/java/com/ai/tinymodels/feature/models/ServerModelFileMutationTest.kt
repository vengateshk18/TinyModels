package com.ai.tinymodels.feature.models

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerModelFileMutationTest {
    @Test fun downloadedModelDeletionUsesTheRuntimeAndDownloadGuards() {
        val detail = src("feature/models/DownloadedFileDetailViewModel.kt").substringAfter("fun onDelete(")
        val list = src("feature/models/DownloadedModelsViewModel.kt").substringAfter("fun delete(model:")
        assertTrue(detail.contains("guardModelRemoval("))
        assertTrue(list.contains("guardModelRemoval("))
        assertFalse(detail.contains("modelManager.unloadModel()"))
        assertFalse(list.contains("modelManager.unloadModel()"))
    }

    @Test fun importAndWorkerPublishWithoutTruncatingAnExistingModel() {
        val imported = src("data/repository/ModelRepositoryImpl.kt").substringAfter("private suspend fun copyAndRegisterModel(")
        val worker = src("data/worker/ModelDownloadWorker.kt")
        assertTrue(imported.contains("ModelStorageGate.publish"))
        assertFalse(imported.contains("targetFile.outputStream()"))
        assertTrue(worker.contains("modelManager.withStorageAccess(modelId)"))
        assertFalse(worker.contains("if (target.exists()) target.delete()"))
    }

    private fun src(path: String) = File("src/main/java/com/ai/tinymodels", path).readText()
}
