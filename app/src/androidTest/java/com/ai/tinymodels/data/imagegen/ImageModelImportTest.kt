package com.ai.tinymodels.data.imagegen

import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ai.tinymodels.core.database.ImageModelDao
import com.ai.tinymodels.core.database.entities.ImageModelEntity
import com.ai.tinymodels.data.repository.SettingsRepositoryImpl
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ImageModelImportTest {
    @Test fun normalAppContentUriWithChatWeightsCannotBecomeAnImageModel() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val cache = File(context.cacheDir, "camera_images").apply { mkdirs() }
        val file = File.createTempFile("chat-", ".gguf", cache)
        try {
            file.writeBytes("GGUF text model".encodeToByteArray())
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val repository = ImageModelRepository(context, EmptyDao(), SettingsRepositoryImpl(context))
            val error = runCatching { repository.importFrom(uri) }.exceptionOrNull() as ImageModelTransferException
            assertEquals(ImageModelTransferIssue.INVALID_FILE, error.reason)
            assertTrue(repository.observeModels().first().isEmpty())
            assertTrue(file.isFile)
        } finally {
            file.delete()
        }
    }

    @Test fun fileUrisAreNotAcceptedForImport() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val repository = ImageModelRepository(context, EmptyDao(), SettingsRepositoryImpl(context))
        val error = runCatching {
            repository.importFrom(Uri.parse("file:///should-not-be-opened.gguf"))
        }.exceptionOrNull() as ImageModelTransferException
        assertEquals(ImageModelTransferIssue.INVALID_FILE, error.reason)
    }

    private class EmptyDao : ImageModelDao {
        override fun observeAll() = MutableStateFlow(emptyList<ImageModelEntity>())
        override suspend fun get(id: String): ImageModelEntity? = null
        override suspend fun upsert(entity: ImageModelEntity): Unit = error("Must not publish an invalid import")
        override suspend fun delete(id: String): Unit = error("Must not change unrelated records")
        override suspend fun clear(): Unit = error("Must not change unrelated records")
    }
}
