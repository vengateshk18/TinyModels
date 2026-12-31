package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.data.repository.ChatActivityCipher
import com.ai.tinymodels.domain.model.WebSearchResult
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.KeyGenerator

class ReplyActivityCodecTest {
    @Test fun promptDispatchAndPostToolPreparationKeepTheirOrderWhenRestored() {
        val original = """{"v":1,"outcome":"COMPLETE","steps":[
            {"phase":"PREPARING","offsetMs":0,"durationMs":8},
            {"phase":"PREPARING","offsetMs":8,"durationMs":3,"preparation":"PROMPT_SENT"},
            {"phase":"USING_TOOL","offsetMs":11,"durationMs":4,"tool":"calculator"},
            {"phase":"PREPARING","offsetMs":15,"durationMs":5,"preparation":"RESUMING"},
            {"phase":"RESPONDING","offsetMs":20,"durationMs":2}
        ],"inputs":{"skills":["Exact math"],"availableTools":["calculator"]}}"""
        val rows = JSONObject(requireNotNull(ReplyActivityCodec.encode(ReplyActivityCodec.decode(original))))
            .getJSONArray("steps")
        assertEquals(listOf("", "PROMPT_SENT", "", "RESUMING", ""),
            List(rows.length()) { rows.getJSONObject(it).optString("preparation") })
        assertEquals("calculator", rows.getJSONObject(2).getString("tool"))
    }

    @Test fun submittedInputsAndActualWebCallSurviveSavingWithoutRawContent() {
        val original = """{"v":1,"outcome":"COMPLETE","steps":[
          {"phase":"SEARCHING","offsetMs":0,"durationMs":18,"read":[],"results":[],"tool":"web_search"}
        ],"inputs":{"skills":["தமிழ் Tutor","தமிழ் Tutor","/private/a","line\nbreak"],
          "availableTools":["calculator","device_snapshot","invalid(argument)"],
          "photoCount":2,"hasSummary":true,"hasCustomInstructions":true,"webSourceCount":3,
          "prompt":"never-store-me","photoPath":"never-store-me"}}"""
        val written = requireNotNull(ReplyActivityCodec.encode(ReplyActivityCodec.decode(original)))
        val encoded = JSONObject(written)
        assertEquals("web_search", encoded.getJSONArray("steps").getJSONObject(0).optString("tool"))
        val inputs = encoded.getJSONObject("inputs")
        assertEquals(listOf("தமிழ் Tutor", "line break"), inputs.getJSONArray("skills").let { a ->
            List(a.length()) { a.getString(it) }
        })
        assertEquals(listOf("calculator", "device_snapshot"), inputs.getJSONArray("availableTools").let { a ->
            List(a.length()) { a.getString(it) }
        })
        assertEquals(2, inputs.getInt("photoCount"))
        assertTrue(inputs.getBoolean("hasSummary"))
        assertTrue(inputs.getBoolean("hasCustomInstructions"))
        assertEquals(3, inputs.getInt("webSourceCount"))
        assertFalse(written.contains("never-store-me"))
    }

    @Test fun liveLabelsPreserveHumanNamesButNotPathsAndCountsAreBounded() {
        val long = "✨" + "🎲".repeat(100)
        val inputs = ReplyInputs(
            skills = listOf(" 🎲 Game: tactics / strategy  ", "கணக்கு", "C:\\private\\secret.txt",
                "content://photos/1", "../prompt", "line\tbreak", long),
            availableTools = List(100) { "calculator" }, photoCount = -1, webSourceCount = Int.MAX_VALUE
        ).bounded()
        assertEquals(listOf("🎲 Game: tactics / strategy", "கணக்கு", "line break", "✨" + "🎲".repeat(79)), inputs.skills)
        assertEquals(listOf("calculator"), inputs.availableTools)
        assertEquals(0, inputs.photoCount)
        assertEquals(1024, inputs.webSourceCount)
    }

    @Test fun legacyOrMalformedOptionalInputsDoNotEraseTimelineOrInventTools() {
        val legacy = """{"v":1,"outcome":"COMPLETE","steps":[
          {"phase":"SEARCHING","offsetMs":0,"durationMs":1,"read":[],"results":[],"tool":"calculator"}
        ]}"""
        for (invalid in listOf(JSONObject.NULL, "not an object", 18)) {
            val restored = requireNotNull(ReplyActivityCodec.decode(JSONObject(legacy).put("inputs", invalid).toString()))
            assertNull(restored.steps.single().toolName)
            assertFalse(JSONObject(ReplyActivityCodec.encode(restored)!!).has("inputs"))
        }
    }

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

    @Test fun `files sent with a prompt are remembered by name only`() {
        val timeline = ReplyTimeline(0L, listOf(ReplyStep(ReplyPhase.RESPONDING, 0L, 5L)), ReplyOutcome.COMPLETE,
            ReplyInputs(photoCount = 1, documents = listOf("Lease.pdf", "/sdcard/private.pdf", "Lease.pdf")))
        val restored = ReplyActivityCodec.decode(ReplyActivityCodec.encode(timeline))?.inputs
        assertEquals(listOf("Lease.pdf"), restored?.documents)
        assertEquals(true, restored?.hasAttachments)
        assertEquals(false, ReplyInputs(webSourceCount = 2).hasAttachments)
    }
}
