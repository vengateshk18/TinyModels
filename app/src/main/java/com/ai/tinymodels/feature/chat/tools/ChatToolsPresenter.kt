package com.ai.tinymodels.feature.chat.tools

import com.ai.tinymodels.core.inference.skills.Skill
import com.ai.tinymodels.core.inference.skills.SkillBudget
import com.ai.tinymodels.core.inference.tools.ChatTool
import com.ai.tinymodels.core.inference.tools.toJson
import com.ai.tinymodels.domain.model.ChatToolSelection

/** One switch on the Tools & skills screen. [name] is the model-facing tool name. */
data class ToolRow(
    val name: String,
    val checked: Boolean,
    val enabled: Boolean,
    val needsInternet: Boolean,
    val tokens: Int,
    /** Names of selected skills that keep this tool on. */
    val requiredBy: List<String> = emptyList(),
    val turnedOffInSettings: Boolean = false,
)

data class SkillRow(
    val skill: Skill,
    val checked: Boolean,
    val enabled: Boolean,
    val tokens: Int,
    val toolNames: List<String>,
)

data class ChatToolsScreenState(
    val tools: List<ToolRow>,
    val skills: List<SkillRow>,
    /** What the selection adds to every message, in estimated tokens. */
    val totalTokens: Int,
    val contextTokens: Int,
    /** True when the selection takes a large share of the model's context window. */
    val heavy: Boolean,
    /** A reply is running; the session cannot be rebuilt until it ends. */
    val busy: Boolean,
    /** Tools and skills this chat sends, not counting web search (it has its own switch). */
    val activeCount: Int,
)

object ChatToolsPresenter {
    /** Above this share of the context window the screen warns that history will be trimmed sooner. */
    const val HEAVY_SHARE = 0.3
    private const val WEB_SEARCH = "web_search"

    fun present(
        selection: ChatToolSelection,
        webSearchAvailable: Boolean,
        webSearchEnabled: Boolean,
        busy: Boolean,
        library: List<Skill>,
        catalog: List<ChatTool>,
        webTools: List<ChatTool>,
        contextTokens: Int,
    ): ChatToolsScreenState {
        val chosenSkills = library.filter { it.id in selection.skills }
        val requiredBy = chosenSkills
            .flatMap { skill -> skill.tools.map { it to skill.name } }
            .groupBy({ it.first }, { it.second })
        val web = ToolRow(
            name = WEB_SEARCH,
            checked = webSearchAvailable && webSearchEnabled,
            enabled = webSearchAvailable && !busy,
            needsInternet = true,
            tokens = webTools.sumOf(::cost),
            turnedOffInSettings = !webSearchAvailable,
        )
        val tools = catalog.map { tool ->
            val name = tool.spec.name
            val holders = requiredBy[name].orEmpty()
            ToolRow(
                name = name,
                checked = name in selection.tools || holders.isNotEmpty(),
                enabled = !busy && holders.isEmpty(),
                needsInternet = false,
                tokens = cost(tool),
                requiredBy = holders,
            )
        }
        val known = catalog.map { it.spec.name }.toSet() + webTools.map { it.spec.name }
        val skills = library.map { skill ->
            SkillRow(
                skill = skill,
                checked = skill.id in selection.skills,
                enabled = !busy,
                tokens = SkillBudget.cost(skill),
                toolNames = skill.tools.filter { it in known },
            )
        }
        val total = ChatCapabilities.assemble(
            selection, webSearchAvailable && webSearchEnabled, webTools, catalog, library
        ).estimatedTokens
        return ChatToolsScreenState(
            tools = listOf(web) + tools,
            skills = skills,
            totalTokens = total,
            contextTokens = contextTokens,
            heavy = contextTokens > 0 && total > contextTokens * HEAVY_SHARE,
            busy = busy,
            activeCount = activeCount(selection, library, catalog.map { it.spec.name }.toSet()),
        )
    }

    /** For the + menu: chosen skills plus the on-device tools they and the user turned on. */
    fun activeCount(selection: ChatToolSelection, library: List<Skill>, catalogNames: Set<String>): Int {
        val skills = library.count { it.id in selection.skills }
        val tools = (selection.tools + ChatCapabilities.requiredTools(selection, library)).count { it in catalogNames }
        return skills + tools
    }

    private fun cost(tool: ChatTool): Int = SkillBudget.estimateTokens(tool.spec.toJson().toString())
}
