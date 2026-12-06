package com.ai.tinymodels.feature.home

/** A contextual advisory shown on the Home dashboard. */
enum class HomeAdvisory {
    /** Thermal status is Light or Moderate. */
    THERMAL_WARM,

    /** Thermal status is Severe or worse. */
    THERMAL_HOT,

    /** Battery is low and the device is not charging. */
    BATTERY_LOW
}

/**
 * Decides which advisory (if any) Home should show from the live device state.
 *
 * Thermal values match [android.os.PowerManager]'s THERMAL_STATUS_* constants;
 * raw ints keep this unit testable on the JVM.
 */
object HomeAdvisoryPolicy {

    fun resolve(thermalState: Int, batteryLevel: Int, charging: Boolean): HomeAdvisory? = when {
        thermalState >= 3 -> HomeAdvisory.THERMAL_HOT
        thermalState >= 1 -> HomeAdvisory.THERMAL_WARM
        batteryLevel in 0..20 && !charging -> HomeAdvisory.BATTERY_LOW
        else -> null
    }
}
