package com.ai.tinymodels.feature.chat.tools

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.ai.tinymodels.R
import com.ai.tinymodels.core.inference.skills.BuiltInSkills
import com.ai.tinymodels.core.inference.skills.Skill

/** People see translated names; the model sees the English tool names and skill text. */
internal object ToolTexts {
    @StringRes
    fun titleRes(toolName: String): Int? = when (toolName) {
        "web_search", "open_page" -> R.string.chat_options_web_search
        "calculator" -> R.string.tool_calculator_title
        "device_snapshot" -> R.string.tool_device_title
        else -> null
    }

    @StringRes
    fun bodyRes(toolName: String): Int? = when (toolName) {
        "web_search" -> R.string.tool_web_search_body
        "calculator" -> R.string.tool_calculator_body
        "device_snapshot" -> R.string.tool_device_body
        else -> null
    }

    fun skillTexts(id: String): Pair<Int, Int>? = when (id) {
        BuiltInSkills.EXACT_MATH -> R.string.skill_exact_math_title to R.string.skill_exact_math_body
        BuiltInSkills.PHONE_CHECKUP -> R.string.skill_phone_checkup_title to R.string.skill_phone_checkup_body
        BuiltInSkills.SHORT_ANSWERS -> R.string.skill_short_answers_title to R.string.skill_short_answers_body
        BuiltInSkills.EXPLAIN_SIMPLY -> R.string.skill_explain_simply_title to R.string.skill_explain_simply_body
        else -> null
    }
}

@Composable
internal fun toolTitle(toolName: String): String =
    ToolTexts.titleRes(toolName)?.let { stringResource(it) } ?: toolName

@Composable
internal fun skillTitle(skill: Skill): String =
    ToolTexts.skillTexts(skill.id)?.let { stringResource(it.first) } ?: skill.name

@Composable
internal fun skillBody(skill: Skill): String =
    ToolTexts.skillTexts(skill.id)?.let { stringResource(it.second) } ?: skill.description
