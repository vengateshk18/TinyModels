package com.ai.tinymodels.feature.chat.tools

import com.ai.tinymodels.core.inference.skills.BuiltInSkills
import com.ai.tinymodels.core.inference.skills.Skill
import com.ai.tinymodels.core.inference.tools.ChatTool
import com.ai.tinymodels.core.inference.tools.ToolSpec
import com.ai.tinymodels.domain.model.ChatToolSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatCapabilitiesTest {
    private fun tool(name: String) = object : ChatTool {
        override val spec = ToolSpec(name, "Does $name.", emptyList())
        override suspend fun run(arguments: Map<String, String>) = name
    }

    private val calculator = tool("calculator")
    private val device = tool("device_snapshot")
    private val web = listOf(tool("web_search"), tool("open_page"))
    private val mathSkill = Skill("builtin-exact-math", "Exact math", "Math.", "Use the calculator.", setOf("calculator"), builtIn = true)
    private val notes = Skill("notes", "Notes", "Notes.", "Write notes.", emptySet(), builtIn = false)

    private fun assemble(selection: ChatToolSelection, webSearch: Boolean = false) =
        ChatCapabilities.assemble(selection, webSearch, web, listOf(calculator, device), listOf(mathSkill, notes))

    @Test fun anOrdinaryChatSendsNothingExtra() {
        val result = assemble(ChatToolSelection.NONE)
        assertTrue(result.tools.isEmpty())
        assertNull(result.systemAddition)
        assertEquals(0, result.estimatedTokens)
    }

    @Test fun onlyTheChosenToolsAreSent() {
        val result = assemble(ChatToolSelection(tools = setOf("device_snapshot")))
        assertEquals(listOf("device_snapshot"), result.tools.map { it.spec.name })
        assertTrue(result.estimatedTokens > 0)
    }

    @Test fun webSearchFollowsItsOwnSwitch() {
        assertEquals(listOf("web_search", "open_page"), assemble(ChatToolSelection.NONE, webSearch = true).tools.map { it.spec.name })
    }

    @Test fun aSkillBringsTheToolsItNeeds() {
        val result = assemble(ChatToolSelection(skills = setOf("builtin-exact-math", "notes")))
        assertEquals(listOf("calculator"), result.tools.map { it.spec.name })
        val block = result.systemAddition!!
        assertTrue(block.contains("## Exact math\nUse the calculator."))
        assertTrue(block.contains("## Notes\nWrite notes."))
        assertEquals(setOf("calculator"), ChatCapabilities.requiredTools(ChatToolSelection(skills = setOf("builtin-exact-math")), listOf(mathSkill)))
    }

    @Test fun deletedSkillsAreIgnored() {
        val result = assemble(ChatToolSelection(skills = setOf("gone")))
        assertNull(result.systemAddition)
    }

    @Test fun theRealCatalogUsesTheBuiltInSkills() {
        assertTrue(BuiltInSkills.all.any { "calculator" in it.tools })
        assertTrue(BuiltInSkills.all.any { "device_snapshot" in it.tools })
    }
}
