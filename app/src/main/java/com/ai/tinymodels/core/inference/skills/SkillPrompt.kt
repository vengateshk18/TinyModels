package com.ai.tinymodels.core.inference.skills

/** The system-prompt block for a chat's selected skills. */
object SkillPrompt {
    fun section(skill: Skill): String = "## ${skill.name}\n${skill.instructions}"

    fun block(skills: List<Skill>): String? {
        if (skills.isEmpty()) return null
        return "# Skills\nFollow these skills whenever they apply.\n\n" + skills.joinToString("\n\n") { section(it) }
    }
}
