package com.ai.tinymodels.feature.home

import com.ai.tinymodels.domain.model.ChatActivityEntry
import com.ai.tinymodels.feature.home.model.DayActivityStats
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Seven calendar days in the device time zone, oldest first and today last. */
object WeekBuckets {

    const val DAYS = 7

    fun activity(entries: List<ChatActivityEntry>, now: Long, zone: ZoneId): List<DayActivityStats> {
        val today = endDate(now, zone).toEpochDay()
        val buckets = List(DAYS) { DayAccumulator() }
        for (entry in entries) {
            if (entry.timestamp > now) continue
            val day = endDate(entry.timestamp, zone).toEpochDay()
            val index = DAYS - 1L - (today - day)
            if (index !in 0 until DAYS.toLong()) continue
            val bucket = buckets[index.toInt()]
            if (entry.isUserMessage) {
                bucket.messagesSent++
                bucket.chats += entry.chatId
            } else {
                bucket.estimatedTokens += entry.estimatedTokens.coerceAtLeast(0)
                if (entry.hasWebSources) bucket.repliesWithSources++
            }
        }
        return buckets.map { bucket ->
            DayActivityStats(bucket.messagesSent, bucket.chats.size, bucket.estimatedTokens, bucket.repliesWithSources)
        }
    }

    private class DayAccumulator {
        var messagesSent = 0
        val chats = mutableSetOf<String>()
        var estimatedTokens = 0L
        var repliesWithSources = 0
    }

    fun endDate(now: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

    fun startOfWindow(endDate: LocalDate, zone: ZoneId): Long =
        endDate.minusDays(DAYS - 1L).atStartOfDay(zone).toInstant().toEpochMilli()
}
