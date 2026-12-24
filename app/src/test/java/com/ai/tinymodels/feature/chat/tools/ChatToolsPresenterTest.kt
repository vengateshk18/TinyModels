package com.ai.tinymodels.feature.chat.tools

import com.ai.tinymodels.core.inference.skills.Skill
import com.ai.tinymodels.core.inference.skills.SkillBudget
import com.ai.tinymodels.core.inference.tools.ChatTool
import com.ai.tinymodels.core.inference.tools.ToolSpec
import com.ai.tinymodels.domain.model.ChatToolSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatToolsPresenterTest {
    private fun tool(name: String) = object : ChatTool {
        override val spec = ToolSpec(name, "Does $name with a fairly long description.", emptyList())
        override suspend fun run(arguments: Map<String, String>) = name
    }

    private val catalog = listOf(tool("calculator"), tool("device_snapshot"))
    private val web = listOf(tool("web_search"), tool("open_page"))
    private val math = Skill("builtin-exact-math", "Exact math", "Math.", "Use the calculator.", setOf("calculator"), true)
    private val notes = Skill("notes", "Notes", "Notes.", "Write notes.", emptySet(), false)

    private fun present(
        selection: ChatToolSelection = ChatToolSelection.NONE,
        webAvailable: Boolean = true,
        webEnabled: Boolean = false,
        busy: Boolean = false,
        contextTokens: Int = 2048,
    ) = ChatToolsPresenter.present(selection, webAvailable, webEnabled, busy, listOf(math, notes), catalog, web, contextTokens)

    @Test fun rowsComeInAFixedOrderWithWhatTheyNeed() {
        val screen = present()
        assertEquals(listOf("web_search", "calculator", "device_snapshot"), screen.tools.map { it.name })
        assertTrue(screen.tools[0].needsInternet)
        assertFalse(screen.tools[1].needsInternet)
        assertEquals(listOf("builtin-exact-math", "notes"), screen.skills.map { it.skill.id })
        assertEquals(SkillBudget.cost(math), screen.skills[0].tokens)
        assertEquals(0, screen.totalTokens)
        assertEquals(0, screen.activeCount)
    }

    @Test fun aChosenSkillHoldsItsToolsOn() {
        val screen = present(ChatToolSelection(skills = setOf("builtin-exact-math")))
        val calculator = screen.tools.single { it.name == "calculator" }
        assertTrue(calculator.checked)
        assertFalse(calculator.enabled)
        assertEquals(listOf("Exact math"), calculator.requiredBy)
        assertEquals(listOf("calculator"), screen.skills[0].toolNames)
        assertEquals(2, screen.activeCount)
        assertTrue(screen.totalTokens > 0)
    }

    @Test fun webSearchFollowsTheSettingsSwitch() {
        val off = present(webAvailable = false, webEnabled = true).tools[0]
        assertFalse(off.checked)
        assertFalse(off.enabled)
        assertTrue(off.turnedOffInSettings)
        val on = present(webEnabled = true)
        assertTrue(on.tools[0].checked)
        assertTrue(on.totalTokens > 0)
        // The + menu already shows web search, so it is not counted again.
        assertEquals(0, on.activeCount)
    }

    @Test fun nothingChangesWhileAReplyIsRunning() {
        val screen = present(ChatToolSelection(tools = setOf("device_snapshot")), busy = true)
        assertTrue(screen.tools.none { it.enabled })
        assertTrue(screen.skills.none { it.enabled })
        assertTrue(screen.busy)
    }

    @Test fun aLargeShareOfTheContextIsFlagged() {
        val selection = ChatToolSelection(tools = setOf("calculator", "device_snapshot"), skills = setOf("builtin-exact-math", "notes"))
        assertFalse(present(selection, contextTokens = 8192).heavy)
        assertTrue(present(selection, contextTokens = 200).heavy)
    }
}
