package com.ai.tinymodels.data.skills

import com.ai.tinymodels.core.inference.skills.BuiltInSkills
import com.ai.tinymodels.core.inference.skills.SkillParseResult
import com.ai.tinymodels.core.inference.skills.SkillProblem
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillRepositoryTest {
    private val directory: File = Files.createTempDirectory("skills").toFile()
    private val repository = SkillRepository(directory, Dispatchers.Unconfined)
    private val notes = "---\nname: Meeting Notes\ndescription: Summaries.\n---\nWrite a short summary."

    @Test fun builtInSkillsAreAlwaysThere() = runBlocking {
        assertEquals(BuiltInSkills.all, repository.skills.first())
    }

    @Test fun anImportedSkillIsSavedAndSurvivesARestart() = runBlocking {
        val result = repository.importText(notes)
        assertTrue(result is SkillParseResult.Ok)
        assertTrue(File(directory, "meeting-notes.md").isFile)
        assertEquals("meeting-notes", repository.skills.first().last().id)

        val reopened = SkillRepository(directory, Dispatchers.Unconfined)
        assertEquals("Write a short summary.", reopened.skills.first().last().instructions)
    }

    @Test fun importingTheSameSkillAgainReplacesIt() = runBlocking {
        repository.importText(notes)
        repository.importText(notes.replace("Write a short summary.", "Write two lines."))
        val imported = repository.skills.first().filterNot { it.builtIn }
        assertEquals(1, imported.size)
        assertEquals("Write two lines.", imported.single().instructions)
    }

    @Test fun skillsOverTheLimitAreRejectedAndNotSaved() = runBlocking {
        val result = repository.importText("---\nname: Big\ndescription: Big.\n---\n" + "word ".repeat(600))
        assertEquals(SkillProblem.TOO_LONG, (result as SkillParseResult.Problem).reason)
        assertTrue(directory.listFiles().isNullOrEmpty())
    }

    @Test fun hugeFilesAreRefusedBeforeReading() = runBlocking {
        val huge = ByteArray(SkillRepository.MAX_FILE_BYTES + 10) { 'a'.code.toByte() }
        val result = repository.import { ByteArrayInputStream(huge) }
        assertEquals(SkillProblem.FILE_TOO_LARGE, (result as SkillParseResult.Problem).reason)
        val unreadable = repository.import { null }
        assertEquals(SkillProblem.UNREADABLE, (unreadable as SkillParseResult.Problem).reason)
    }

    @Test fun deletingRemovesOnlyImportedSkills() = runBlocking {
        repository.importText(notes)
        repository.delete("meeting-notes")
        repository.delete(BuiltInSkills.all.first().id)
        assertFalse(File(directory, "meeting-notes.md").exists())
        assertEquals(BuiltInSkills.all, repository.skills.first())
    }
}
