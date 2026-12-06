package com.ai.tinymodels.feature.home

import com.ai.tinymodels.domain.model.ChatActivityEntry
import com.ai.tinymodels.feature.home.model.DayActivityStats
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class WeekBucketsTest {

    @Test
    fun `daily recap groups messages chats tokens and sourced replies by local date`() {
        val zone = ZoneId.of("Asia/Kolkata")
        val yesterday = millis("2026-12-04T18:20:00Z")
        val today = millis("2026-12-04T18:40:00Z")
        val now = millis("2026-12-05T00:10:00Z")
        val entries = listOf(
            ChatActivityEntry("chat-a", yesterday, isUserMessage = true),
            ChatActivityEntry("chat-a", today, isUserMessage = true),
            ChatActivityEntry("chat-a", today + 10L, isUserMessage = true),
            ChatActivityEntry("chat-b", today, isUserMessage = true),
            ChatActivityEntry("chat-c", today, isUserMessage = false, estimatedTokens = 4_400, hasWebSources = true),
            ChatActivityEntry("chat-a", today + 20L, isUserMessage = false, estimatedTokens = 4_020),
            ChatActivityEntry("chat-d", now + 1L, isUserMessage = true)
        )

        val recap = WeekBuckets.activity(entries, now, zone)

        assertEquals(DayActivityStats(messagesSent = 1, chatsUsed = 1), recap[5])
        assertEquals(DayActivityStats(messagesSent = 3, chatsUsed = 2, estimatedTokens = 8_420, repliesWithSources = 1), recap[6])
        assertEquals(DayActivityStats(), recap[0])
    }

    @Test
    fun `a message after local midnight counts under the new day`() {
        val beforeMidnight = millis("2026-12-04T18:20:00Z")
        val afterMidnight = millis("2026-12-04T18:40:00Z")
        val now = millis("2026-12-05T00:10:00Z")

        assertEquals(
            listOf(0, 0, 0, 0, 0, 1, 1),
            messageCounts(listOf(beforeMidnight, afterMidnight), now, ZoneId.of("Asia/Kolkata"))
        )
    }

    @Test
    fun `the earliest visible day starts at local midnight even across daylight saving`() {
        val zone = ZoneId.of("America/New_York")
        val now = millis("2026-11-03T13:00:00Z")
        val cutoff = millis("2026-10-28T04:00:00Z")
        val today = millis("2026-11-03T12:00:00Z")

        assertEquals(cutoff, WeekBuckets.startOfWindow(WeekBuckets.endDate(now, zone), zone))
        assertEquals(
            listOf(1, 0, 0, 0, 0, 0, 2),
            messageCounts(listOf(cutoff - 1, cutoff, today, today + 1, now + 1), now, zone)
        )
    }

    private fun messageCounts(timestamps: List<Long>, now: Long, zone: ZoneId): List<Int> =
        WeekBuckets.activity(timestamps.map { ChatActivityEntry("chat", it, isUserMessage = true) }, now, zone)
            .map { it.messagesSent }

    private fun millis(date: String) = Instant.parse(date).toEpochMilli()
}
