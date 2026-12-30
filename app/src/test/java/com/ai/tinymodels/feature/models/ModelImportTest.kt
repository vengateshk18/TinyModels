package com.ai.tinymodels.feature.models

import android.net.Uri
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ModelImportTest {
    private val importer = mockk<LocalModelImporter>()
    private val said = mutableListOf<String>()

    @Test fun showsTheNameAndProgressThenTheResult() = runTest {
        val finish = CompletableDeferred<Unit>()
        every { importer.name(any()) } returns "Llama 3.2 3B.gguf"
        coEvery { importer.invoke(any(), any()) } coAnswers {
            secondArg<(Long, Long) -> Unit>()(50, 100); finish.await(); "Imported"
        }
        val import = ModelImport(this, importer, StandardTestDispatcher(testScheduler), said::add)
        import.start(mockk<Uri>())
        assertEquals("shown at once, before the file is opened", ModelImportProgress(0, -1), import.progress.value)
        runCurrent()
        assertEquals(ModelImportProgress(50, 100, "Llama 3.2 3B.gguf"), import.progress.value)
        finish.complete(Unit); runCurrent()
        assertNull(import.progress.value)
        assertEquals(listOf("Imported"), said)
    }

    @Test fun cancelClosesTheDialogAndSaysNothing() = runTest {
        every { importer.name(any()) } returns null
        coEvery { importer.invoke(any(), any()) } coAnswers { awaitCancellation() }
        val import = ModelImport(this, importer, StandardTestDispatcher(testScheduler), said::add)
        import.start(mockk<Uri>()); runCurrent()
        import.cancel(); runCurrent()
        assertNull(import.progress.value)
        assertTrue(said.isEmpty())
    }

    @Test fun aSecondFileWaitsForTheUserToFinishTheFirst() = runTest {
        var runs = 0
        every { importer.name(any()) } returns null
        coEvery { importer.invoke(any(), any()) } coAnswers { runs++; awaitCancellation() }
        val import = ModelImport(this, importer, StandardTestDispatcher(testScheduler), said::add)
        repeat(2) { import.start(mockk<Uri>()) }; runCurrent()
        assertEquals(1, runs)
        import.cancel()
    }

    @Test fun everyScreenThatImportsUsesTheSameDialogAndCanCancel() {
        val root = File("src/main/java/com/ai/tinymodels")
        val users = root.walk().filter { it.extension == "kt" && it.name != "ModelImportDialog.kt" }
            .filter { "ModelImportDialog(" in it.readText() }.toList()
        assertEquals(setOf("HomeScreen.kt", "ModelsTabScreen.kt", "SettingsScreen.kt"), users.map { it.name }.toSet())
        for (screen in users) assertTrue("${screen.name} can cancel", Regex("ModelImportDialog\\([^)]*cancelImport").containsMatchIn(screen.readText()))
        val importers = root.walk().filter { it.extension == "kt" && it.name !in setOf("LocalModelImporter.kt", "ModelImport.kt") }
            .filter { Regex("localModelImporter\\(").containsMatchIn(it.readText()) }
        assertFalse("no screen copies files on its own", importers.any())
    }
}
