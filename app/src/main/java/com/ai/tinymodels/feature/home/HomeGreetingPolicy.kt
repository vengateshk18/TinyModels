package com.ai.tinymodels.feature.home

/** Time-of-day greeting shown in the Home top bar. */
enum class HomeGreeting {
    MORNING,
    AFTERNOON,
    EVENING,
    NIGHT
}

object HomeGreetingPolicy {

    fun forHour(hour: Int): HomeGreeting = when (hour) {
        in 5..11 -> HomeGreeting.MORNING
        in 12..16 -> HomeGreeting.AFTERNOON
        in 17..21 -> HomeGreeting.EVENING
        else -> HomeGreeting.NIGHT
    }
}
