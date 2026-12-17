package com.ai.tinymodels.core.inference.skills

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillParserTest {
    private fun ok(text: String): Skill {
        val result = SkillParser.parse(text)
        assertTrue("expected a skill, got $result", result is SkillParseResult.Ok)
        return (result as SkillParseResult.Ok).skill
    }

    private fun problem(text: String): SkillParseResult.Problem {
        val result = SkillParser.parse(text)
        assertTrue("expected a problem, got $result", result is SkillParseResult.Problem)
        return result as SkillParseResult.Problem
    }

    @Test fun readsTheAgentSkillsFormat() {
        val skill = ok(
            """
            ---
            name: Meeting Notes
            description: Turns rough notes into a summary with action items.
            allowed-tools: calculator device_snapshot
            ---
            # Meeting notes
            Write a three-line summary, then list action items with owners.
            """.trimIndent()
        )
        assertEquals("meeting-notes", skill.id)
        assertEquals("Meeting Notes", skill.name)
        assertEquals("Turns rough notes into a summary with action items.", skill.description)
        assertEquals(setOf("calculator", "device_snapshot"), skill.tools)
        assertEquals("# Meeting notes\nWrite a three-line summary, then list action items with owners.", skill.instructions)
        assertFalse(skill.builtIn)
    }

    @Test fun foldedDescriptionsQuotesAndCommaToolLists() {
        val skill = ok(
            "﻿---\r\nname: \"Trip planner\"\r\ndescription: >\r\n  Plans short trips\r\n  with a day-by-day list.\r\n" +
                "allowed-tools: \"calculator, web_search\"\r\nlicense: MIT\r\n---\r\n\r\nKeep each day to three items.\r\n"
        )
        assertEquals("trip-planner", skill.id)
        assertEquals("Trip planner", skill.name)
        assertEquals("Plans short trips with a day-by-day list.", skill.description)
        assertEquals(setOf("calculator", "web_search"), skill.tools)
        assertEquals("Keep each day to three items.", skill.instructions)
    }

    @Test fun missingPartsAreReported() {
        assertEquals(SkillProblem.NO_FRONTMATTER, problem("Just some instructions.").reason)
        assertEquals(SkillProblem.NO_FRONTMATTER, problem("---\nname: a\ndescription: b\nBody without an end").reason)
        assertEquals(SkillProblem.NO_NAME, problem("---\ndescription: b\n---\nBody").reason)
        assertEquals(SkillProblem.NO_NAME, problem("---\nname: !!!\ndescription: b\n---\nBody").reason)
        assertEquals(SkillProblem.NO_DESCRIPTION, problem("---\nname: a\n---\nBody").reason)
        assertEquals(SkillProblem.NO_INSTRUCTIONS, problem("---\nname: a\ndescription: b\n---\n   \n").reason)
    }

    @Test fun eachSkillHasATokenLimit() {
        val tooLong = problem("---\nname: Long\ndescription: Too long.\n---\n" + "word ".repeat(420))
        assertEquals(SkillProblem.TOO_LONG, tooLong.reason)
        assertTrue(tooLong.tokens!! > SkillBudget.MAX_TOKENS_PER_SKILL)

        val fits = ok("---\nname: Fits\ndescription: Fits.\n---\n" + "word ".repeat(380))
        assertTrue(SkillBudget.cost(fits) <= SkillBudget.MAX_TOKENS_PER_SKILL)
    }

    @Test fun otherScriptsCountAboutOneTokenPerCharacter() {
        assertEquals(1, SkillBudget.estimateTokens("abcd"))
        assertEquals(2, SkillBudget.estimateTokens("abcde"))
        assertEquals(3, SkillBudget.estimateTokens("ab日本"))
        assertEquals(0, SkillBudget.estimateTokens(""))
    }

    @Test fun builtInSkillsFitTheLimitAndUseRealTools() {
        val known = setOf("calculator", "device_snapshot", "web_search", "open_page")
        assertTrue(BuiltInSkills.all.size >= 4)
        BuiltInSkills.all.forEach { skill ->
            assertTrue(skill.id, skill.builtIn && skill.id.startsWith("builtin-"))
            assertTrue(skill.id, SkillBudget.cost(skill) <= SkillBudget.MAX_TOKENS_PER_SKILL)
            assertTrue(skill.id, known.containsAll(skill.tools))
        }
        assertEquals(BuiltInSkills.all.size, BuiltInSkills.all.map { it.id }.toSet().size)
    }

    @Test fun imported_skills_never_take_a_built_in_id() {
        val skill = ok("---\nname: builtin exact math\ndescription: Mine.\n---\nDo it my way.")
        assertFalse(skill.id.startsWith("builtin-"))
    }

    @Test fun thePromptCarriesOnlyTheSelectedSkillsInstructions() {
        val block = SkillPrompt.block(listOf(BuiltInSkills.all[0], BuiltInSkills.all[2]))!!
        assertTrue(block.startsWith("# Skills"))
        assertTrue(block.contains("## ${BuiltInSkills.all[0].name}\n${BuiltInSkills.all[0].instructions}"))
        assertTrue(block.contains("## ${BuiltInSkills.all[2].name}"))
        assertFalse(block.contains(BuiltInSkills.all[1].instructions))
        assertEquals(null, SkillPrompt.block(emptyList()))
    }
}
