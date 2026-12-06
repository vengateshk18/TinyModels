package com.ai.tinymodels.core.ui

import java.util.Locale
import kotlin.math.round

/** Compact, locale-independent counts for dense UI (1.2K, 3.4M, 1B). */
object CompactNumber {

    private val units = arrayOf("K", "M", "B")

    fun format(count: Long): String {
        val safe = count.coerceAtLeast(0L)
        if (safe < 1_000) return safe.toString()

        var scaled = safe.toDouble()
        var unit = -1
        // Promote values that would round to 1000 of the current unit, so
        // 999_999 reads "1M" rather than "1000.0K".
        while (scaled >= 999.95 && unit < units.lastIndex) {
            scaled /= 1_000.0
            unit++
        }
        val rounded = round(scaled * 10.0) / 10.0
        return if (rounded % 1.0 == 0.0) {
            "${rounded.toInt()}${units[unit]}"
        } else {
            "%.1f%s".format(Locale.US, rounded, units[unit])
        }
    }
}
