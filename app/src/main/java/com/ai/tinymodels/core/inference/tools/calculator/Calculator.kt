package com.ai.tinymodels.core.inference.tools.calculator

import java.time.Clock

/**
 * Exact answers for the model: arithmetic and percentages, unit conversion, date
 * differences and time zones. Every answer echoes what was worked out, and every
 * problem comes back as a line starting with "Error:" so the model can retry.
 */
class Calculator(private val clock: Clock = Clock.systemDefaultZone()) {
    private val timeZones = TimeZoneCalculation(clock)
    private val dates = DateCalculation(clock)

    fun evaluate(input: String): String {
        val text = input.trim().removePrefix("=").trim().trimEnd('=', '?').trim()
        if (text.isEmpty()) return error("there is nothing to calculate")
        return try {
            timeZones.tryEvaluate(text)
                ?: dates.tryEvaluate(text)
                ?: UnitConversion.tryEvaluate(text)
                ?: "$text = ${NumberText.format(MathEvaluator.evaluate(text))}"
        } catch (problem: CalcException) {
            error(problem.message ?: "this cannot be worked out")
        } catch (problem: ArithmeticException) {
            error(problem.message ?: "this cannot be worked out")
        }
    }

    private fun error(reason: String) = "Error: $reason. Write it like: $EXAMPLES."

    companion object {
        const val EXAMPLES = "12.5 * (3 + 4), 15% of 80, 80 + 15%, sqrt(2), 5 km to mi, 72 F to C, " +
            "days between 2026-01-01 and 2026-12-25, today + 30 days, now in Tokyo, 9:30 London to Tokyo"
    }
}
