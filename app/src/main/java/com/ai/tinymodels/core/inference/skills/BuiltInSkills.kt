package com.ai.tinymodels.core.inference.skills

import com.ai.tinymodels.core.inference.tools.calculator.CalculatorTool
import com.ai.tinymodels.core.inference.tools.device.DeviceSnapshotTool

/** Short skills that ship with the app. Instructions stay in English, which small models follow best. */
object BuiltInSkills {
    const val EXACT_MATH = "builtin-exact-math"
    const val PHONE_CHECKUP = "builtin-phone-checkup"
    const val SHORT_ANSWERS = "builtin-short-answers"
    const val EXPLAIN_SIMPLY = "builtin-explain-simply"

    val all: List<Skill> = listOf(
        Skill(
            id = EXACT_MATH,
            name = "Exact math",
            description = "Uses the calculator for numbers, units, dates and time zones.",
            instructions = "When the user's message involves numbers, units, dates or time zones, call the " +
                "calculator tool instead of working it out yourself. Show the expression you used and the result. " +
                "If the calculator returns an error, fix the expression and try once more.",
            tools = setOf(CalculatorTool.NAME),
            builtIn = true,
        ),
        Skill(
            id = PHONE_CHECKUP,
            name = "Phone check-up",
            description = "Reads memory, storage, battery and heat before giving tips.",
            instructions = "When the user asks about this phone's memory, storage, battery, heat or speed, call " +
                "device_snapshot first. Report the numbers and the time they were measured. Then give at most three " +
                "short, practical tips based on those numbers.",
            tools = setOf(DeviceSnapshotTool.NAME),
            builtIn = true,
        ),
        Skill(
            id = SHORT_ANSWERS,
            name = "Short answers",
            description = "Keeps replies to a few sentences.",
            instructions = "Answer in at most three sentences unless the user asks for more detail. " +
                "Put the direct answer first. Skip greetings and filler.",
            tools = emptySet(),
            builtIn = true,
        ),
        Skill(
            id = EXPLAIN_SIMPLY,
            name = "Explain simply",
            description = "Explains in everyday words for beginners.",
            instructions = "Explain like you are talking to a beginner. Use short sentences, everyday words and " +
                "bullet points. Explain any technical word the first time you use it, and give one small real-life example.",
            tools = emptySet(),
            builtIn = true,
        ),
    )

    val ids: Set<String> = all.map { it.id }.toSet()
}
