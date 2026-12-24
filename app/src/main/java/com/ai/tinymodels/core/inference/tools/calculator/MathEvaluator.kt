package com.ai.tinymodels.core.inference.tools.calculator

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** A problem the user (or model) can fix; the message is shown to them. */
internal class CalcException(message: String) : Exception(message)

/** Plain decimal text without floating-point noise: 0.1 + 0.2 prints as 0.3. */
internal object NumberText {
    private val SMALL = BigDecimal("0.0001")
    private val HUGE = BigDecimal("1E21")

    fun format(value: BigDecimal, maxDecimals: Int = 10): String {
        if (value.signum() == 0) return "0"
        val size = value.abs()
        return when {
            size >= HUGE -> value.round(MathContext(15, RoundingMode.HALF_UP)).stripTrailingZeros().toString()
            size < SMALL -> value.round(MathContext(10, RoundingMode.HALF_UP)).stripTrailingZeros().toString()
            else -> value.setScale(maxDecimals, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        }.let { if (it == "-0") "0" else it }
    }
}

/**
 * A small recursive-descent parser over [BigDecimal]. It understands numbers, + - * / ^,
 * brackets, calculator-style percentages, a few functions and constants — and nothing else.
 * No text is ever executed.
 */
internal object MathEvaluator {
    private val PRECISION = MathContext.DECIMAL128
    private const val MAX_EXPONENT = 9_999

    private sealed interface Token {
        data class Number(val value: BigDecimal) : Token
        data class Symbol(val char: Char) : Token
        data class Word(val text: String) : Token
    }

    private data class Value(val number: BigDecimal, val percent: Boolean = false)

    fun evaluate(text: String): BigDecimal {
        val parser = Parser(tokenize(text))
        val value = parser.expression()
        parser.expectEnd()
        return value.number
    }

    private fun tokenize(text: String): List<Token> {
        val tokens = mutableListOf<Token>()
        var index = 0
        while (index < text.length) {
            val char = text[index]
            when {
                char.isWhitespace() -> index++
                char.isDigit() || (char == '.' && text.getOrNull(index + 1)?.isDigit() == true) -> {
                    val end = numberEnd(text, index)
                    val literal = text.substring(index, end).replace(",", "")
                    tokens += Token.Number(literal.toBigDecimalOrNull() ?: throw CalcException("\"$literal\" is not a number"))
                    index = end
                }
                char == '*' && text.getOrNull(index + 1) == '*' -> { tokens += Token.Symbol('^'); index += 2 }
                char in "+-*/^%()," -> { tokens += Token.Symbol(char); index++ }
                char == '×' || char == '·' -> { tokens += Token.Symbol('*'); index++ }
                char == '÷' -> { tokens += Token.Symbol('/'); index++ }
                char == '−' || char == '–' -> { tokens += Token.Symbol('-'); index++ }
                char == 'π' -> { tokens += Token.Word("pi"); index++ }
                char.isLetter() -> {
                    var end = index
                    while (end < text.length && (text[end].isLetterOrDigit() || text[end] == '_')) end++
                    when (val word = text.substring(index, end).lowercase()) {
                        "x" -> tokens += Token.Symbol('*')
                        "of" -> tokens += Token.Symbol('o')
                        else -> tokens += Token.Word(word)
                    }
                    index = end
                }
                else -> throw CalcException("unexpected \"$char\"")
            }
        }
        return tokens
    }

    /** Digits, thousands commas (1,000), one decimal point and an optional exponent (1e3). */
    private fun numberEnd(text: String, start: Int): Int {
        var index = start
        fun digitsAt(at: Int, count: Int) = (at until at + count).all { text.getOrNull(it)?.isDigit() == true }
        while (index < text.length) {
            val char = text[index]
            when {
                char.isDigit() || char == '.' -> index++
                char == ',' && digitsAt(index + 1, 3) && text.getOrNull(index + 4)?.isDigit() != true -> index++
                (char == 'e' || char == 'E') && (text.getOrNull(index + 1)?.isDigit() == true ||
                    (text.getOrNull(index + 1) in listOf('+', '-') && text.getOrNull(index + 2)?.isDigit() == true)) -> index += 2
                else -> break
            }
        }
        return index
    }

    private class Parser(private val tokens: List<Token>) {
        private var position = 0

        private fun peekSymbol(): Char? = (tokens.getOrNull(position) as? Token.Symbol)?.char

        private fun take(char: Char): Boolean {
            if (peekSymbol() != char) return false
            position++
            return true
        }

        fun expectEnd() {
            val extra = tokens.getOrNull(position) ?: return
            throw CalcException("unexpected ${describe(extra)}")
        }

        fun expression(): Value {
            var left = term()
            while (true) {
                val operator = peekSymbol()?.takeIf { it == '+' || it == '-' } ?: return left
                position++
                val right = term()
                // Calculator percentages: 80 + 15% adds 15% of 80.
                val amount = if (right.percent) left.number.multiply(right.number, PRECISION) else right.number
                left = Value(if (operator == '+') left.number.add(amount, PRECISION) else left.number.subtract(amount, PRECISION))
            }
        }

        private fun term(): Value {
            var left = unary()
            while (true) {
                val operator = peekSymbol()?.takeIf { it == '*' || it == '/' || it == 'o' } ?: return left
                position++
                val right = unary()
                left = Value(
                    if (operator == '/') divide(left.number, right.number)
                    else left.number.multiply(right.number, PRECISION)
                )
            }
        }

        private fun unary(): Value = when {
            take('-') -> unary().let { it.copy(number = it.number.negate()) }
            take('+') -> unary()
            else -> power()
        }

        private fun power(): Value {
            val base = postfix()
            if (!take('^')) return base
            return Value(raise(base.number, unary().number))
        }

        private fun postfix(): Value {
            var value = primary()
            while (take('%')) value = Value(value.number.divide(BigDecimal(100), PRECISION), percent = true)
            return value
        }

        private fun primary(): Value {
            val token = tokens.getOrNull(position) ?: throw CalcException("the expression ends too early")
            position++
            return when (token) {
                is Token.Number -> Value(token.value)
                is Token.Symbol -> {
                    if (token.char != '(') throw CalcException("unexpected ${describe(token)}")
                    val inner = expression()
                    if (!take(')')) throw CalcException("a \")\" is missing")
                    inner.copy(percent = false)
                }
                is Token.Word -> word(token.text)
            }
        }

        private fun word(name: String): Value {
            when (name) {
                "pi" -> return Value(BigDecimal(Math.PI.toString()))
                "e" -> return Value(BigDecimal(Math.E.toString()))
            }
            if (!take('(')) throw CalcException("unknown word \"$name\"")
            val arguments = mutableListOf<BigDecimal>()
            if (!take(')')) {
                do arguments += expression().number while (take(','))
                if (!take(')')) throw CalcException("a \")\" is missing after $name(")
            }
            return Value(function(name, arguments))
        }

        private fun describe(token: Token): String = when (token) {
            is Token.Number -> "number ${token.value.toPlainString()}"
            is Token.Symbol -> "\"${if (token.char == 'o') "of" else token.char}\""
            is Token.Word -> "word \"${token.text}\""
        }
    }

    private fun divide(left: BigDecimal, right: BigDecimal): BigDecimal {
        if (right.signum() == 0) throw CalcException("cannot divide by zero")
        return left.divide(right, PRECISION)
    }

    private fun raise(base: BigDecimal, exponent: BigDecimal): BigDecimal {
        val whole = exponent.stripTrailingZeros().scale() <= 0
        if (whole) {
            if (exponent.abs() > BigDecimal(MAX_EXPONENT)) throw CalcException("the result is too large")
            val n = exponent.toInt()
            if (base.signum() == 0 && n < 0) throw CalcException("cannot divide by zero")
            return base.pow(n, PRECISION)
        }
        return fromDouble(Math.pow(base.toDouble(), exponent.toDouble()), "a negative number has no real root like that")
    }

    private fun function(name: String, arguments: List<BigDecimal>): BigDecimal {
        fun one(): BigDecimal {
            if (arguments.size != 1) throw CalcException("$name() takes one number")
            return arguments[0]
        }
        fun degrees(value: BigDecimal) = Math.toRadians(value.toDouble())
        // Trig results are snapped to 12 places so sin(30) is 0.5, not 0.49999999999999994.
        fun trig(result: Double) = fromDouble(result, "$name() has no value there").setScale(12, RoundingMode.HALF_UP)
        return when (name) {
            "sqrt" -> one().also { if (it.signum() < 0) throw CalcException("a negative number has no real square root") }
                .let { fromDouble(Math.sqrt(it.toDouble()), "no square root") }
            "cbrt" -> fromDouble(Math.cbrt(one().toDouble()), "no cube root")
            "abs" -> one().abs()
            "floor" -> one().setScale(0, RoundingMode.FLOOR)
            "ceil" -> one().setScale(0, RoundingMode.CEILING)
            "round" -> when (arguments.size) {
                1 -> arguments[0].setScale(0, RoundingMode.HALF_UP)
                2 -> arguments[0].setScale(arguments[1].toInt().coerceIn(0, 20), RoundingMode.HALF_UP)
                else -> throw CalcException("round() takes a number and, optionally, how many decimals")
            }
            "ln" -> logarithm(one()) { Math.log(it) }
            "log" -> logarithm(one()) { Math.log10(it) }
            "log2" -> logarithm(one()) { Math.log(it) / Math.log(2.0) }
            "exp" -> fromDouble(Math.exp(one().toDouble()), "the result is too large")
            "sin" -> trig(Math.sin(degrees(one())))
            "cos" -> trig(Math.cos(degrees(one())))
            "tan" -> {
                val radians = degrees(one())
                if (Math.abs(Math.cos(radians)) < 1e-12) throw CalcException("tan() is undefined there")
                trig(Math.tan(radians))
            }
            "min" -> arguments.minOrNull() ?: throw CalcException("min() needs at least one number")
            "max" -> arguments.maxOrNull() ?: throw CalcException("max() needs at least one number")
            "pow" -> if (arguments.size == 2) raise(arguments[0], arguments[1]) else throw CalcException("pow() takes two numbers")
            else -> throw CalcException("unknown function \"$name\"")
        }
    }

    private fun logarithm(value: BigDecimal, log: (Double) -> Double): BigDecimal {
        if (value.signum() <= 0) throw CalcException("logarithms need a number above zero")
        return fromDouble(log(value.toDouble()), "no logarithm")
    }

    private fun fromDouble(value: Double, problem: String): BigDecimal {
        if (value.isNaN()) throw CalcException(problem)
        if (value.isInfinite()) throw CalcException("the result is too large")
        return BigDecimal(value.toString())
    }
}
