package com.ai.tinymodels.data.repository

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.database.DownloadedModelDao
import com.ai.tinymodels.core.database.ModelFileDao
import com.ai.tinymodels.core.database.entities.DownloadedModelEntity
import com.ai.tinymodels.core.database.entities.ModelFileEntity
import com.ai.tinymodels.core.network.HuggingFaceApi
import com.ai.tinymodels.domain.model.FileDownloadStatus
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Before
import org.junit.Test

/**
 * Validates the SAF import guards in [ModelRepositoryImpl.importModel]:
 * unsupported model files are rejected and already-registered files are not
 * duplicated.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ModelRepositoryImplImportTest {

    private val context = mockk<Context>()
    private val resolver = mockk<ContentResolver>(relaxed = true)
    private val downloadedModelDao = mockk<DownloadedModelDao>(relaxed = true)
    private val modelFileDao = mockk<ModelFileDao>(relaxed = true)
    private val api = mockk<HuggingFaceApi>(relaxed = true)
    private val dispatchers = object : DispatcherProvider {
        private val test = UnconfinedTestDispatcher()
        override val main = test
        override val io = test
        override val default: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Default
    }

    @get:Rule val dir = TemporaryFolder()

    private lateinit var repo: ModelRepositoryImpl

    @Before
    fun setUp() {
        every { context.contentResolver } returns resolver
        every { context.filesDir } answers { dir.root }
        every { context.getString(any()) } answers { firstArg<Int>().toString() }
        every { context.getString(any(), *anyVararg()) } answers {
            firstArg<Int>().toString() + "(" + invocation.args.drop(1)
                .flatMap { arg -> if (arg is Array<*>) arg.toList() else listOf(arg) }
                .joinToString(",") + ")"
        }
        repo = ModelRepositoryImpl(context, downloadedModelDao, modelFileDao, api, dispatchers)
    }

    private fun sourceUriServing(fileName: String): Uri {
        val cursor = mockk<Cursor>(relaxed = true)
        every { cursor.moveToFirst() } returns true
        every { cursor.getColumnIndexOrThrow(any()) } returns 0
        every { cursor.getString(0) } returns fileName
        every { resolver.query(any(), any(), any(), any(), any()) } returns cursor
        return mockk()
    }

    @Test
    fun `import rejects unsupported model files`() = runTest {
        val result = repo.importModel(sourceUriServing("notes.txt"))

        assertTrue(result is AppResult.Error)
        assertTrue(
            (result as AppResult.Error).error.message
                ?.contains(R.string.model_import_invalid_file_type.toString()) == true
        )
    }

    @Test
    fun `import rejects task files that this build cannot run`() = runTest {
        val result = repo.importModel(sourceUriServing("model.task"))

        assertTrue(result is AppResult.Error)
        assertTrue(
            (result as AppResult.Error).error.message
                ?.contains(R.string.model_import_unsupported_format.toString()) == true
        )
    }

    @Test
    fun `import rejects tflite files that this build cannot run`() = runTest {
        val result = repo.importModel(sourceUriServing("model.tflite"))

        assertTrue(result is AppResult.Error)
        assertTrue(
            (result as AppResult.Error).error.message
                ?.contains(R.string.model_import_unsupported_format.toString()) == true
        )
    }

    @Test
    fun `an unregistered on-disk model cannot be overwritten by import`() = runTest {
        val modelDir = File(dir.root, "models/duplicate").apply { mkdirs() }
        val target = File(modelDir, "duplicate.gguf").apply { writeText("keep these model bytes") }
        coEvery { downloadedModelDao.getById("duplicate") } returns null
        val source = sourceUriServing("duplicate.gguf")
        every { resolver.openInputStream(source) } returns ByteArrayInputStream("do not replace".toByteArray())

        val result = repo.importModel(source)

        assertTrue(result is AppResult.Error)
        assertEquals("keep these model bytes", target.readText())
        assertEquals(setOf(target.name), modelDir.list()!!.toSet())
    }

    @Test
    fun `import rejects already-registered files`() = runTest {
        val fileName = "mymodel.litertlm"
        coEvery { downloadedModelDao.getById("mymodel") } returns DownloadedModelEntity(
            modelId = "mymodel",
            author = "imported",
            libraryName = "litertlm",
            pipelineTag = "text-generation",
            localPath = "/tmp/mymodel",
            downloadedAt = 0L
        )
        coEvery { modelFileDao.getByModelId("mymodel") } returns listOf(
            ModelFileEntity(
                modelId = "mymodel",
                fileName = fileName,
                status = FileDownloadStatus.DOWNLOADED.name,
                sizeBytes = 1L,
                localPath = "/tmp/mymodel",
                error = null,
                isImported = true
            )
        )

        val result = repo.importModel(sourceUriServing(fileName))

        assertTrue(result is AppResult.Error)
        assertTrue(
            (result as AppResult.Error).error.message
                ?.contains(R.string.model_import_already_exists.toString()) == true
        )
    }
}
