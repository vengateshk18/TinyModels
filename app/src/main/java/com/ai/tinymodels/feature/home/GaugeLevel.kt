package com.ai.tinymodels.feature.home

/** Severity of a gauge, independent of which colour the theme assigns. */
enum class GaugeLevel { OK, WARN, CRITICAL }

/** Which end of the scale is bad. RAM/disk are high-is-bad; battery is low-is-bad. */
enum class GaugeDirection { HIGHER_IS_WORSE, LOWER_IS_WORSE }

object GaugeLevelPolicy {

    fun of(percent: Int, direction: GaugeDirection): GaugeLevel {
        val clamped = percent.coerceIn(0, 100)
        return when (direction) {
            GaugeDirection.HIGHER_IS_WORSE -> when {
                clamped >= 90 -> GaugeLevel.CRITICAL
                clamped >= 75 -> GaugeLevel.WARN
                else -> GaugeLevel.OK
            }
            GaugeDirection.LOWER_IS_WORSE -> when {
                clamped <= 10 -> GaugeLevel.CRITICAL
                clamped <= 25 -> GaugeLevel.WARN
                else -> GaugeLevel.OK
            }
        }
    }
}
