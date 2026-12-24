package com.ai.tinymodels.core.inference.skills

/**
 * Reusable instructions the model follows when selected for a chat. Only the name and
 * instructions reach the model; the description is for people choosing a skill.
 * [tools] names the tools the skill relies on (`calculator`, `device_snapshot`, `web_search`).
 */
data class Skill(
    val id: String,
    val name: String,
    val description: String,
    val instructions: String,
    val tools: Set<String>,
    val builtIn: Boolean,
)

enum class SkillProblem { NO_FRONTMATTER, NO_NAME, NO_DESCRIPTION, NO_INSTRUCTIONS, TOO_LONG, FILE_TOO_LARGE, UNREADABLE }

sealed interface SkillParseResult {
    data class Ok(val skill: Skill) : SkillParseResult
    /** [tokens] is the estimated size when the skill is [SkillProblem.TOO_LONG]. */
    data class Problem(val reason: SkillProblem, val tokens: Int? = null) : SkillParseResult
}
