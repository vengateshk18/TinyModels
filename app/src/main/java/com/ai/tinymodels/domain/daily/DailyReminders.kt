package com.ai.tinymodels.domain.daily

/**
 * Which daily notifications are wanted; [digest] is null while the papers are off. Both are on until the user turns
 * them off, but nothing is sent before Android's own permission is given.
 */
data class DailyReminders(val digest: DigestTime? = null, val games: Boolean = false)
