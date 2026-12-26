package com.ai.tinymodels.feature.chat.voice

import com.ai.tinymodels.domain.model.TinyLook
import com.ai.tinymodels.domain.model.TinyOutfit
import com.ai.tinymodels.domain.model.TinyShell
import com.ai.tinymodels.domain.voice.VoiceCatalog
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.domain.voice.ReplyLanguage
import com.ai.tinymodels.domain.voice.VoicePreferences
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechInputPolicyTest {
    @Test fun errorsSeparateSilenceNetworkAudioAndLanguage() {
        val actions = mapOf(
            1 to SpeechInputAction.NETWORK, 2 to SpeechInputAction.NETWORK, 3 to SpeechInputAction.AUDIO,
            4 to SpeechInputAction.NETWORK, 6 to SpeechInputAction.NO_SPEECH, 7 to SpeechInputAction.NO_SPEECH,
            9 to SpeechInputAction.PERMISSION, 12 to SpeechInputAction.LANGUAGE, 13 to SpeechInputAction.LANGUAGE
        )
        actions.forEach { (code, action) -> assertEquals(action, SpeechInputPolicy.errorAction(code)) }
    }

    @Test fun transientFailuresRetryOnceAndOnlyLocalLanguageFailuresFallBack() {
        for (code in listOf(5, 8, 11)) {
            assertTrue(SpeechInputPolicy.retry(code, local = false, alreadyRetried = false))
            assertFalse(SpeechInputPolicy.retry(code, local = false, alreadyRetried = true))
        }
        assertFalse(SpeechInputPolicy.retry(10, local = true, alreadyRetried = false))
        assertTrue(SpeechInputPolicy.retry(13, local = true, alreadyRetried = false))
        assertFalse(SpeechInputPolicy.retry(13, local = false, alreadyRetried = false))
    }

    @Test fun onDeviceSupportMustMatchLanguageRegionAndScriptWhenRequested() {
        assertTrue(SpeechInputPolicy.installed("ta", listOf("en-US", "ta-IN")))
        assertFalse(SpeechInputPolicy.installed("ta", listOf("en-US")))
        assertFalse(SpeechInputPolicy.installed("en-GB", listOf("en-US")))
        assertFalse(SpeechInputPolicy.installed("zh-Hant", listOf("zh-Hans-CN")))
    }

    @Test fun microphonePermissionCanRecoverFromBothKindsOfDenial() {
        assertEquals(MicPermissionAction.EXPLAIN, micPermissionAction(granted = false, refused = true, rationale = true))
        assertEquals(MicPermissionAction.SETTINGS, micPermissionAction(granted = false, refused = true, rationale = false))
        assertEquals(MicPermissionAction.START, micPermissionAction(granted = true, refused = true, rationale = false))
    }

    /** "Only this time" runs out and leaves no trace: Android can still ask, so Settings would be the wrong place. */
    @Test fun aTapAsksAgainUnlessAndroidJustRefusedToAsk() {
        assertEquals(MicPermissionAction.REQUEST, micPermissionAction(granted = false, refused = false, rationale = false))
        assertEquals(MicPermissionAction.EXPLAIN, micPermissionAction(granted = false, refused = false, rationale = true))
        val source = java.io.File("src/main/java/com/ai/tinymodels/feature/chat/voice/MicPermission.kt").readText()
        assertFalse("an old answer must not decide", source.contains("getSharedPreferences"))
    }

    @Test fun listeningContinuesWhenAReplyEndsWithSomethingSilent() {
        // "Great! 😊": the emoji is never spoken, but the reply is over.
        assertTrue(VoiceModePolicy.replySpoken("a", "a", streaming = false, handedOverId = "a"))
        assertFalse("more text may come", VoiceModePolicy.replySpoken("a", "a", streaming = true, handedOverId = null))
        assertFalse("its end is not with the voice yet", VoiceModePolicy.replySpoken("a", "a", streaming = false, handedOverId = null))
        assertFalse("an older reply", VoiceModePolicy.replySpoken("a", "b", streaming = false, handedOverId = "b"))
        assertFalse(VoiceModePolicy.replySpoken(null, null, streaming = false, handedOverId = null))
    }

    @Test fun everyNaturalVoiceHasItsOwnVisibleTiny() {
        val own = TinyLook(TinyShell.NIGHT, TinyOutfit.CROWN)
        val looks = VoiceCatalog.natural.map { voiceLook(it.id, own) }
        assertEquals(looks.size, looks.toSet().size)
        assertTrue("hidden under the head", looks.none { it.outfit in setOf(TinyOutfit.SCARF, TinyOutfit.BOW, TinyOutfit.NONE) })
        assertEquals("automatic keeps the user's Tiny", own, voiceLook("", own))
    }

    @Test fun languageSearchFindsNativeEnglishLocalizedAndUnaccentedNames() {
        for (query in listOf("தமிழ்", "  TAMIL  ", "ta")) {
            assertTrue(ReplyLanguage.search(query, Locale.ENGLISH).any { it.tag == "ta" })
        }
        assertEquals("de", ReplyLanguage.search("allemand", Locale.FRENCH).single().tag)
        assertEquals("es", ReplyLanguage.search("espanol", Locale.ENGLISH).single().tag)
        assertTrue(ReplyLanguage.search("fjwz", Locale.ENGLISH).isEmpty())
    }

    @Test fun olderVoicePreferencesKeepExistingSettingsAndUsePhoneInputLanguage() {
        val old = VoicePreferences.decode("""{"voice":"natural:F2","speed":1.2,"tone":"calm"}""")
        assertEquals("natural:F2", old.voiceId)
        assertEquals(1.2f, old.speed, 0f)
        assertEquals("", old.inputLanguage)
        assertEquals("ta", VoicePreferences.decode(old.copy(inputLanguage = "ta").encode()).inputLanguage)
    }

    @Test fun tinyRespondsToTheCurrentActivityBeforeIdleErrors() {
        fun mood(state: VoiceVisualState, searching: Boolean = false, recognizing: Boolean = false) =
            voiceCharacterMood(state, loading = false, searching, recognizing, queued = false, inputError = true)
        assertEquals(TinyMood.TALKING, mood(VoiceVisualState.SPEAKING))
        assertEquals(TinyMood.LISTENING, mood(VoiceVisualState.LISTENING))
        assertEquals(TinyMood.READING, mood(VoiceVisualState.THINKING, recognizing = true))
        assertEquals(TinyMood.CURIOUS, mood(VoiceVisualState.THINKING, searching = true))
        assertEquals(TinyMood.THINKING, mood(VoiceVisualState.THINKING))
        assertEquals(TinyMood.CONFUSED, mood(VoiceVisualState.IDLE))
    }
}
