package com.ai.tinymodels.domain.daily

import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** The player's own calendar day; tests pass a fixed one. */
class DailyClock(val today: () -> LocalDate, private val fixedZone: ZoneId? = null) {
    @Inject constructor() : this({ LocalDate.now() })

    val zone: ZoneId get() = fixedZone ?: ZoneId.systemDefault()
}
