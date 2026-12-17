package com.ai.tinymodels.data.skills

import com.ai.tinymodels.core.inference.skills.BuiltInSkills
import com.ai.tinymodels.core.inference.skills.Skill
import com.ai.tinymodels.core.inference.skills.SkillParseResult
import com.ai.tinymodels.core.inference.skills.SkillParser
import com.ai.tinymodels.core.inference.skills.SkillProblem
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Built-in skills plus the SKILL.md files the user imported, kept as the original text
 * in app-private storage (`files/skills/<id>.md`). A file is checked against the token
 * limit before it is saved, so every stored skill fits.
 */
class SkillRepository(private val directory: File, private val io: CoroutineDispatcher) {
    private val changes = MutableStateFlow(0)

    val skills: Flow<List<Skill>> = changes.map { BuiltInSkills.all + imported() }.flowOn(io)

    suspend fun importText(text: String): SkillParseResult = withContext(io) {
        val result = SkillParser.parse(text)
        if (result is SkillParseResult.Ok) {
            directory.mkdirs()
            File(directory, "${result.skill.id}.md").writeText(text)
            changes.update { it + 1 }
        }
        result
    }

    /** Reads at most [MAX_FILE_BYTES] from [open], so a huge file is refused cheaply. */
    suspend fun import(open: () -> InputStream?): SkillParseResult {
        val bytes = withContext(io) {
            runCatching { open()?.use { readUpTo(it, MAX_FILE_BYTES + 1) } }.getOrNull()
        } ?: return SkillParseResult.Problem(SkillProblem.UNREADABLE)
        if (bytes.size > MAX_FILE_BYTES) return SkillParseResult.Problem(SkillProblem.FILE_TOO_LARGE)
        return importText(bytes.toString(Charsets.UTF_8))
    }

    suspend fun delete(id: String) = withContext(io) {
        if (id in BuiltInSkills.ids) return@withContext
        File(directory, "$id.md").takeIf { it.parentFile == directory }?.delete()
        changes.update { it + 1 }
    }

    private fun imported(): List<Skill> =
        directory.listFiles { file -> file.isFile && file.name.endsWith(".md") }.orEmpty()
            .sortedBy { it.name }
            .mapNotNull { file ->
                val text = runCatching { file.readText() }.getOrNull() ?: return@mapNotNull null
                (SkillParser.parse(text) as? SkillParseResult.Ok)?.skill
            }

    private fun readUpTo(input: InputStream, limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (output.size() < limit) {
            val read = input.read(buffer, 0, minOf(buffer.size, limit - output.size()))
            if (read < 0) break
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    companion object {
        const val MAX_FILE_BYTES = 64 * 1024
    }
}
