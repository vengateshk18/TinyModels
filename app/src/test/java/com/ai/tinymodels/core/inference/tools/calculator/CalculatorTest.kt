package com.ai.tinymodels.core.inference.tools.calculator

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorTest {
    /** Thursday 2026-12-17, 14:30 on a phone set to India time. */
    private val clock = Clock.fixed(Instant.parse("2026-12-17T09:00:00Z"), ZoneId.of("Asia/Kolkata"))
    private val calculator = Calculator(clock)

    private fun check(input: String, expected: String) = assertEquals(expected, calculator.evaluate(input))
    private fun fails(input: String) {
        val result = calculator.evaluate(input)
        assertTrue("$input -> $result", result.startsWith("Error:"))
    }

    @Test fun arithmeticFollowsTheUsualOrder() {
        check("12 * 7", "12 * 7 = 84")
        check("2 + 3 * 4", "2 + 3 * 4 = 14")
        check("(2 + 3) * 4", "(2 + 3) * 4 = 20")
        check("10 / 4", "10 / 4 = 2.5")
        check("2 ^ 10", "2 ^ 10 = 1024")
        check("2 ^ 3 ^ 2", "2 ^ 3 ^ 2 = 512")
        check("2 ^ -2", "2 ^ -2 = 0.25")
        check("-2 ^ 2", "-2 ^ 2 = -4")
        check("(-2) ^ 2", "(-2) ^ 2 = 4")
        check("-(3 - 5)", "-(3 - 5) = 2")
    }

    @Test fun decimalsAreExactNotFloatingPoint() {
        check("0.1 + 0.2", "0.1 + 0.2 = 0.3")
        check("1 / 3", "1 / 3 = 0.3333333333")
        check("2 / 3", "2 / 3 = 0.6666666667")
        check("123456789012345678 * 10", "123456789012345678 * 10 = 1234567890123456780")
        check("19.99 * 3", "19.99 * 3 = 59.97")
    }

    @Test fun everydayNotationIsUnderstood() {
        check("7 × 6", "7 × 6 = 42")
        check("8 ÷ 2", "8 ÷ 2 = 4")
        check("9 − 4", "9 − 4 = 5")
        check("2 x 3", "2 x 3 = 6")
        check("1,000 * 3", "1,000 * 3 = 3000")
        check("= 5 + 5", "5 + 5 = 10")
    }

    @Test fun percentagesWorkLikeACalculator() {
        check("15% of 80", "15% of 80 = 12")
        check("80 + 15%", "80 + 15% = 92")
        check("200 - 10%", "200 - 10% = 180")
        check("50 * 10%", "50 * 10% = 5")
        check("15%", "15% = 0.15")
    }

    @Test fun functionsAndConstants() {
        check("sqrt(2)", "sqrt(2) = 1.4142135624")
        check("sqrt(16)", "sqrt(16) = 4")
        check("round(2.567, 2)", "round(2.567, 2) = 2.57")
        check("round(2.5)", "round(2.5) = 3")
        check("abs(-7.5)", "abs(-7.5) = 7.5")
        check("max(3, 9, 4)", "max(3, 9, 4) = 9")
        check("min(3, 9, 4)", "min(3, 9, 4) = 3")
        check("sin(30)", "sin(30) = 0.5")
        check("log(1000)", "log(1000) = 3")
        check("pi * 2", "pi * 2 = 6.2831853072")
    }

    @Test fun badInputIsExplainedNeverExecuted() {
        fails("")
        fails("2 +")
        fails("hello")
        fails("8 / 0")
        fails("sqrt(-1)")
        fails("(1 + 2")
        fails("Runtime.getRuntime().exec(\"rm\")")
        fails("2 ^ 100000")
    }

    @Test fun unitConversions() {
        check("5 km to mi", "5 km = 3.106856 mi")
        check("72 F to C", "72 °F = 22.222222 °C")
        check("100 °C in °F", "100 °C = 212 °F")
        check("0 K to C", "0 K = -273.15 °C")
        check("100 km/h in mph", "100 km/h = 62.137119 mph")
        check("2 kg to lb", "2 kg = 4.409245 lb")
        check("3 cups to ml", "3 cup = 709.76471 ml")
        check("1 GB to MB", "1 GB = 1000 MB")
        check("1 GiB to MiB", "1 GiB = 1024 MiB")
        check("90 minutes to hours", "90 min = 1.5 h")
        check("5 in to cm", "5 in = 12.7 cm")
        check("convert 2 * 3 feet to m", "6 ft = 1.8288 m")
        check("1 acre to m2", "1 acre = 4046.856422 m²")
        fails("5 km to kg")
    }

    @Test fun dateDifferences() {
        check(
            "days between 2026-01-01 and 2026-12-25",
            "From 2026-01-01 to 2026-12-25: 358 days (51 weeks and 1 day, or 11 months and 24 days)."
        )
        check("days until 2026-12-25", "From 2026-12-17 to 2026-12-25: 8 days (1 week and 1 day).")
        check("days since 2026-12-10", "From 2026-12-10 to 2026-12-17: 7 days (1 week).")
        check(
            "from 25 December 2026 to Jan 1, 2027",
            "From 2026-12-25 to 2027-01-01: 7 days (1 week)."
        )
        check("2026-12-25", "2026-12-25 is a Friday, 8 days after today (2026-12-17).")
        check("yesterday", "2026-12-16 is a Wednesday, 1 day before today (2026-12-17).")
    }

    @Test fun dateArithmetic() {
        check("today + 45 days", "2026-12-17 + 45 days = 2027-01-31 (Sunday)")
        check("2026-01-31 + 1 month", "2026-01-31 + 1 month = 2026-02-28 (Saturday)")
        check("2026-12-17 - 2 weeks", "2026-12-17 - 2 weeks = 2026-12-03 (Thursday)")
        check("tomorrow + 1 year", "2026-12-18 + 1 year = 2027-12-18 (Saturday)")
        fails("2026-02-30 + 1 day")
    }

    @Test fun timeZones() {
        check("now in Tokyo", "Now in Tokyo (Asia/Tokyo, UTC+09:00): 18:00, Thursday 2026-12-17.")
        check("time in Asia/Kolkata", "Now in Asia/Kolkata (Asia/Kolkata, UTC+05:30): 14:30, Thursday 2026-12-17.")
        check(
            "9:30 London to Tokyo",
            "09:30 in London (Europe/London, UTC+00:00) is 18:30 in Tokyo (Asia/Tokyo, UTC+09:00), the same day."
        )
        check(
            "9am PST to IST",
            "09:00 in PST (America/Los_Angeles, UTC-08:00) is 22:30 in IST (Asia/Kolkata, UTC+05:30), the same day."
        )
        check(
            "11 pm New York to Tokyo",
            "23:00 in New York (America/New_York, UTC-05:00) is 13:00 in Tokyo (Asia/Tokyo, UTC+09:00), the next day."
        )
        check(
            "3:00 pm in Chennai",
            "15:00 in Chennai (Asia/Kolkata, UTC+05:30) is 15:00 here (Asia/Kolkata, UTC+05:30), the same day."
        )
        check("now in UTC+2", "Now in UTC+2 (UTC+02:00, UTC+02:00): 11:00, Thursday 2026-12-17.")
        fails("now in Atlantis")
    }

    @Test fun theToolPassesTheExpressionThrough() = runBlocking {
        val tool = CalculatorTool(calculator)
        assertEquals("calculator", tool.spec.name)
        assertEquals(listOf("expression"), tool.spec.parameters.map { it.name })
        assertEquals("12 * 7 = 84", tool.run(mapOf("expression" to "12 * 7")))
        assertTrue(tool.run(emptyMap()).startsWith("Error:"))
    }
}
