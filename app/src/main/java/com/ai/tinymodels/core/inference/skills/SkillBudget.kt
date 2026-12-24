package com.ai.tinymodels.core.inference.skills

/**
 * Every selected skill rides along with every message, and small models often have a
 * 2,048-token window, so each skill has a hard size limit.
 */
object SkillBudget {
    const val MAX_TOKENS_PER_SKILL = 500

    /**
     * A deliberately cautious estimate: about four ASCII characters per token, and one
     * token per character for other scripts (Tamil, Hindi, Japanese, Russian…).
     */
    fun estimateTokens(text: String): Int {
        var ascii = 0
        var other = 0
        for (char in text) if (char.code < 128) ascii++ else other++
        return (ascii + 3) / 4 + other
    }

    /** What the skill adds to the prompt: its heading and instructions. */
    fun cost(skill: Skill): Int = estimateTokens(SkillPrompt.section(skill))
}
