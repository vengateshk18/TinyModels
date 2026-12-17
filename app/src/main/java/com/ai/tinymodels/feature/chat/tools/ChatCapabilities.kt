package com.ai.tinymodels.feature.chat.tools

import com.ai.tinymodels.core.inference.skills.Skill
import com.ai.tinymodels.core.inference.skills.SkillBudget
import com.ai.tinymodels.core.inference.skills.SkillPrompt
import com.ai.tinymodels.core.inference.tools.ChatTool
import com.ai.tinymodels.core.inference.tools.toJson
import com.ai.tinymodels.domain.model.ChatToolSelection

/** What one chat actually sends: the tools to bind and the skills block for the system prompt. */
data class AssembledCapabilities(
    val tools: List<ChatTool>,
    val skills: List<Skill>,
    val systemAddition: String?,
    /** Rough prompt cost of the tool declarations and skills, added to every message. */
    val estimatedTokens: Int,
)

object ChatCapabilities {
    /**
     * Only selected tools and skills are sent; an ordinary chat sends nothing. A selected
     * skill brings the tools it relies on. Web search follows its own switch.
     */
    fun assemble(
        selection: ChatToolSelection,
        webSearch: Boolean,
        webTools: List<ChatTool>,
        catalog: List<ChatTool>,
        library: List<Skill>,
    ): AssembledCapabilities {
        val skills = library.filter { it.id in selection.skills }
        val wanted = selection.tools + skills.flatMap { it.tools }
        val tools = catalog.filter { it.spec.name in wanted } + if (webSearch) webTools else emptyList()
        val addition = SkillPrompt.block(skills)
        val tokens = tools.sumOf { SkillBudget.estimateTokens(it.spec.toJson().toString()) } +
            (addition?.let(SkillBudget::estimateTokens) ?: 0)
        return AssembledCapabilities(tools, skills, addition, tokens)
    }

    /** Tools that stay on because a selected skill needs them. */
    fun requiredTools(selection: ChatToolSelection, library: List<Skill>): Set<String> =
        library.filter { it.id in selection.skills }.flatMap { it.tools }.toSet()
}
