package com.ai.tinymodels.core.inference.tools.calculator

import java.math.BigDecimal
import java.math.MathContext

/** "5 km to mi", "72 F in C", "convert 2 * 3 feet to m". US customary volumes; decimal and binary data units. */
internal object UnitConversion {
    private val PRECISION = MathContext.DECIMAL128

    enum class Kind { LENGTH, MASS, VOLUME, TEMPERATURE, DATA, TIME, SPEED, AREA }

    /** [factor] converts one of this unit to the kind's base unit (metre, kilogram, litre, byte, second, m/s, m²). */
    data class Unit(val symbol: String, val kind: Kind, val factor: BigDecimal)

    private val units: Map<String, Unit> = buildMap {
        fun add(symbol: String, kind: Kind, factor: String, vararg aliases: String) {
            val unit = Unit(symbol, kind, BigDecimal(factor))
            (aliases.toList() + symbol).forEach { put(it.lowercase(), unit) }
        }
        fun ratio(numerator: String, denominator: String) =
            BigDecimal(numerator).divide(BigDecimal(denominator), PRECISION).toPlainString()

        add("mm", Kind.LENGTH, "0.001", "millimeter", "millimeters", "millimetre", "millimetres")
        add("cm", Kind.LENGTH, "0.01", "centimeter", "centimeters", "centimetre", "centimetres")
        add("m", Kind.LENGTH, "1", "meter", "meters", "metre", "metres")
        add("km", Kind.LENGTH, "1000", "kilometer", "kilometers", "kilometre", "kilometres")
        add("in", Kind.LENGTH, "0.0254", "inch", "inches", "\"")
        add("ft", Kind.LENGTH, "0.3048", "foot", "feet", "'")
        add("yd", Kind.LENGTH, "0.9144", "yard", "yards")
        add("mi", Kind.LENGTH, "1609.344", "mile", "miles")
        add("nmi", Kind.LENGTH, "1852", "nautical mile", "nautical miles")

        add("mg", Kind.MASS, "0.000001", "milligram", "milligrams")
        add("g", Kind.MASS, "0.001", "gram", "grams")
        add("kg", Kind.MASS, "1", "kgs", "kilogram", "kilograms", "kilo", "kilos")
        add("t", Kind.MASS, "1000", "tonne", "tonnes", "metric ton", "metric tons")
        add("oz", Kind.MASS, "0.028349523125", "ounce", "ounces")
        add("lb", Kind.MASS, "0.45359237", "lbs", "pound", "pounds")
        add("st", Kind.MASS, "6.35029318", "stone", "stones")

        add("ml", Kind.VOLUME, "0.001", "milliliter", "milliliters", "millilitre", "millilitres")
        add("l", Kind.VOLUME, "1", "liter", "liters", "litre", "litres")
        add("tsp", Kind.VOLUME, "0.00492892159375", "teaspoon", "teaspoons")
        add("tbsp", Kind.VOLUME, "0.01478676478125", "tablespoon", "tablespoons")
        add("cup", Kind.VOLUME, "0.2365882365", "cups")
        add("fl oz", Kind.VOLUME, "0.0295735295625", "floz", "fluid ounce", "fluid ounces")
        add("pt", Kind.VOLUME, "0.473176473", "pint", "pints")
        add("qt", Kind.VOLUME, "0.946352946", "quart", "quarts")
        add("gal", Kind.VOLUME, "3.785411784", "gallon", "gallons")

        add("°C", Kind.TEMPERATURE, "1", "c", "celsius", "degc", "centigrade")
        add("°F", Kind.TEMPERATURE, "1", "f", "fahrenheit", "degf")
        add("K", Kind.TEMPERATURE, "1", "kelvin", "kelvins")

        add("B", Kind.DATA, "1", "byte", "bytes")
        add("KB", Kind.DATA, "1000", "kilobyte", "kilobytes")
        add("MB", Kind.DATA, "1000000", "megabyte", "megabytes")
        add("GB", Kind.DATA, "1000000000", "gigabyte", "gigabytes")
        add("TB", Kind.DATA, "1000000000000", "terabyte", "terabytes")
        add("KiB", Kind.DATA, "1024", "kibibyte", "kibibytes")
        add("MiB", Kind.DATA, "1048576", "mebibyte", "mebibytes")
        add("GiB", Kind.DATA, "1073741824", "gibibyte", "gibibytes")
        add("TiB", Kind.DATA, "1099511627776", "tebibyte", "tebibytes")

        add("ms", Kind.TIME, "0.001", "millisecond", "milliseconds")
        add("s", Kind.TIME, "1", "sec", "secs", "second", "seconds")
        add("min", Kind.TIME, "60", "mins", "minute", "minutes")
        add("h", Kind.TIME, "3600", "hr", "hrs", "hour", "hours")
        add("day", Kind.TIME, "86400", "d", "days")
        add("week", Kind.TIME, "604800", "wk", "weeks")

        add("m/s", Kind.SPEED, "1", "mps", "meters per second", "metres per second")
        add("km/h", Kind.SPEED, ratio("1000", "3600"), "kmh", "kph", "kmph", "kilometers per hour", "kilometres per hour")
        add("mph", Kind.SPEED, "0.44704", "miles per hour")
        add("knot", Kind.SPEED, ratio("1852", "3600"), "kn", "knots")

        add("m²", Kind.AREA, "1", "sq m", "square meter", "square meters", "square metre", "square metres")
        add("km²", Kind.AREA, "1000000", "sq km", "square kilometer", "square kilometers", "square kilometre", "square kilometres")
        add("cm²", Kind.AREA, "0.0001", "sq cm", "square centimeter", "square centimeters")
        add("ft²", Kind.AREA, "0.09290304", "sq ft", "square foot", "square feet")
        add("yd²", Kind.AREA, "0.83612736", "sq yd", "square yard", "square yards")
        add("mi²", Kind.AREA, "2589988.110336", "sq mi", "square mile", "square miles")
        add("acre", Kind.AREA, "4046.8564224", "acres")
        add("ha", Kind.AREA, "10000", "hectare", "hectares")
    }

    /** The trailing space is a lookahead so "5 in to cm" finds both " in" and " to". */
    private val KEYWORD = Regex("\\s+(to|in|into|as)(?=\\s)", RegexOption.IGNORE_CASE)

    fun find(text: String): Unit? {
        var key = text.trim().lowercase().trimEnd('.')
            .replace("^2", "²")
            .replace(Regex("^(sq|square)\\s*"), "sq ")
            .replace(Regex("\\s+"), " ")
            .removePrefix("degrees ").removePrefix("degree ").removePrefix("deg ")
        key = key.replace(Regex("([a-z])2$"), "$1²")
        if (key.startsWith("°")) key = "°" + key.drop(1).trim()
        return units[key] ?: units[key.replace(" ", "")]
    }

    /** Null when the text is not a conversion; throws when it is one that cannot be done. */
    fun tryEvaluate(text: String): String? {
        for (match in KEYWORD.findAll(text).toList().asReversed()) {
            val target = find(text.substring(match.range.last + 1)) ?: continue
            val left = text.substring(0, match.range.first).trim()
                .replace(Regex("^convert\\s+", RegexOption.IGNORE_CASE), "")
            val split = unitStart(left)
            if (split <= 0) continue
            val source = find(left.substring(split)) ?: continue
            val amount = MathEvaluator.evaluate(left.substring(0, split))
            if (source.kind != target.kind) {
                throw CalcException("cannot convert ${source.kind.name.lowercase()} (${source.symbol}) to ${target.kind.name.lowercase()} (${target.symbol})")
            }
            val result = convert(amount, source, target)
            return "${NumberText.format(amount, 6)} ${source.symbol} = ${NumberText.format(result, 6)} ${target.symbol}"
        }
        return null
    }

    /** Where the unit begins: just after the last digit or ")" of the amount ("m2" counts as a unit). */
    private fun unitStart(left: String): Int {
        val normalized = left.replace(Regex("([A-Za-z])2\\b"), "$1²")
        val last = normalized.indexOfLast { it.isDigit() || it == ')' }
        return if (last < 0) -1 else last + 1
    }

    fun convert(amount: BigDecimal, from: Unit, to: Unit): BigDecimal {
        if (from.kind == Kind.TEMPERATURE) return fromKelvin(toKelvin(amount, from.symbol), to.symbol)
        return amount.multiply(from.factor, PRECISION).divide(to.factor, PRECISION)
    }

    private val KELVIN_OFFSET = BigDecimal("273.15")
    private val NINE_FIFTHS = BigDecimal("1.8")
    private val THIRTY_TWO = BigDecimal("32")

    private fun toKelvin(value: BigDecimal, symbol: String): BigDecimal = when (symbol) {
        "°C" -> value.add(KELVIN_OFFSET)
        "°F" -> value.subtract(THIRTY_TWO).divide(NINE_FIFTHS, PRECISION).add(KELVIN_OFFSET)
        else -> value
    }

    private fun fromKelvin(value: BigDecimal, symbol: String): BigDecimal = when (symbol) {
        "°C" -> value.subtract(KELVIN_OFFSET)
        "°F" -> value.subtract(KELVIN_OFFSET).multiply(NINE_FIFTHS, PRECISION).add(THIRTY_TWO)
        else -> value
    }
}
