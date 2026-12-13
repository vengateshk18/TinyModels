package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.data.repository.ChatActivityCipher
import com.ai.tinymodels.domain.model.WebSearchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.KeyGenerator

class ReplyActivityCodecTest {
    @Test fun restoredTimelineHasOnlyRelativeIntervalsAndDisplayableSearchMetadata() {
        val start = 4_567_123_000_000L
        val search = ReplyStep(
            ReplyPhase.SEARCHING, start + 123_750_000L, query = "Chennai weather",
            results = listOf(
                WebSearchResult("private title", "https://first.org/path?token=hidden", "private snippet"),
                WebSearchResult("second", "https://second.org/path", "private snippet")
            ),
            openedUrls = listOf("https://second.org/path", "https://user:pw@secret.org/account"),
            searchOutcome = SearchOutcome.FOUND
        )
        val timeline = ReplyTimeline.start(start).advance(search)
            .advance(ReplyStep(ReplyPhase.THINKING, start + 234_250_000L))
            .advance(ReplyStep(ReplyPhase.RESPONDING, start + 345_125_000L))
            .finish(ReplyOutcome.COMPLETE, start + 456_250_000L)
        val json = requireNotNull(ReplyActivityCodec.encode(timeline))
        for (secret in listOf("private", "token=", "secret.org", "/path", start.toString())) {
            assertFalse(json.contains(secret))
        }
        val restored = requireNotNull(ReplyActivityCodec.decode(json))
        assertEquals(0L, restored.startedAtNanos)
        assertEquals(ReplyOutcome.COMPLETE, restored.outcome)
        assertEquals(null, restored.activePhase)
        assertEquals(timeline.timing(start), restored.timing(Long.MAX_VALUE))
        assertEquals(timeline.steps.map { it.durationMs }, restored.steps.map { it.durationMs })
        val result = restored.steps[1]
        assertEquals("Chennai weather", result.query)
        assertEquals(listOf("first.org", "second.org"), timelineDomains(result.results.map { it.url }))
        assertEquals(listOf("second.org"), timelineDomains(result.openedUrls))
        assertEquals(SearchOutcome.FOUND, result.searchOutcome)
    }

    @Test fun failedPageReadKeepsTheAttemptButNeverClaimsItWasRead() {
        val attempted = ReplyStep(ReplyPhase.SEARCHING, 1_000_000L,
            requestedUrl = "https://example.org/private?k=123", searchOutcome = SearchOutcome.FAILED)
        val timeline = ReplyTimeline.start(0L).advance(attempted).finish(ReplyOutcome.FAILED, 2_000_000L)
        val restored = ReplyActivityCodec.decode(ReplyActivityCodec.encode(timeline))!!
        assertEquals(ReplyOutcome.FAILED, restored.outcome)
        val page = restored.steps.last()
        assertEquals("https://example.org", page.requestedUrl)
        assertTrue(page.openedUrls.isEmpty())
        assertEquals(SearchOutcome.FAILED, page.searchOutcome)
    }

    @Test fun rejectsLiveIncompleteUnknownAndMalformedRecordsInsteadOfInventingActivity() {
        val live = ReplyTimeline.start()
        assertNull(ReplyActivityCodec.encode(live))
        val json = ReplyActivityCodec.encode(live.finish(ReplyOutcome.CANCELLED))!!
        assertEquals(ReplyOutcome.CANCELLED, ReplyActivityCodec.decode(json)?.outcome)
        listOf(null, "", "{}", "broken", json.replace("CANCELLED", "RUNNING"),
            json.replace("PREPARING", "UNKNOWN"), json.replace("durationMs", "other")
        ).forEach { assertNull(ReplyActivityCodec.decode(it)) }
    }

    @Test fun encryptedMetadataIsBoundToThisChatAndKeyAndDoesNotFallBackToPlaintext() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val cipher = ChatActivityCipher { key }
        val encrypted = requireNotNull(cipher.seal("chat-a", "private search"))
        assertFalse(encrypted.contains("private"))
        assertNotEquals(encrypted, cipher.seal("chat-a", "private search"))
        assertEquals("private search", cipher.open("chat-a", encrypted))
        assertNull(cipher.open("chat-b", encrypted))
        assertNull(cipher.open("chat-a", encrypted.drop(1)))
        val missingKey = ChatActivityCipher { error("Key unavailable") }
        assertNull(missingKey.open("chat-a", encrypted))
        assertNull(missingKey.seal("chat-a", "private search"))
    }
}
