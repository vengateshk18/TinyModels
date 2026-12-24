package com.ai.tinymodels.core.inference.tools.calculator

import com.ai.tinymodels.core.inference.tools.ChatTool
import com.ai.tinymodels.core.inference.tools.ToolParameter
import com.ai.tinymodels.core.inference.tools.ToolSpec

/** The model-facing calculator. Runs on the phone, needs no permission and no internet. */
class CalculatorTool(private val calculator: Calculator = Calculator()) : ChatTool {
    override val spec = ToolSpec(
        name = NAME,
        description = "Exact calculator. Use it for any math instead of working it out yourself: " +
            "+ - * / ^ ( ), percentages, sqrt/round/min/max, unit conversion, days between dates, " +
            "date plus or minus days, and time zones (trig uses degrees).",
        parameters = listOf(ToolParameter("expression", "What to work out, for example: ${Calculator.EXAMPLES}"))
    )

    override suspend fun run(arguments: Map<String, String>): String =
        calculator.evaluate(arguments["expression"].orEmpty())

    companion object {
        const val NAME = "calculator"
    }
}
