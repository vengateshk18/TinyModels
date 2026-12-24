package com.ai.tinymodels.domain.daily

/** Which daily notifications the user asked for; [digest] is null while the papers are off. */
data class DailyReminders(val digest: DigestTime? = null, val challenge: Boolean = false)
