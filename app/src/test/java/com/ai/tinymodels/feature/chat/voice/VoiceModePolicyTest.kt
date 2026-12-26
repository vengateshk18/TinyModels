package com.ai.tinymodels.feature.chat.voice

import com.ai.tinymodels.feature.chat.model.UiChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceModePolicyTest {

    @Test
    fun `mic is enabled only for ready idle model`() {
        assertTrue(
            VoiceModePolicy.micEnabled(
                isModelReady = true,
                isGenerating = false,
                isListening = false,
                isVoiceProcessing = false
            )
        )
        assertFalse(
            VoiceModePolicy.micEnabled(
                isModelReady = false,
                isGenerating = false,
                isListening = false,
                isVoiceProcessing = false
            )
        )
        assertFalse(
            VoiceModePolicy.micEnabled(
                isModelReady = true,
                isGenerating = true,
                isListening = false,
                isVoiceProcessing = false
            )
        )
        assertFalse(
            VoiceModePolicy.micEnabled(
                isModelReady = true,
                isGenerating = false,
                isListening = false,
                isVoiceProcessing = true
            )
        )
    }

    @Test
    fun `mic tap is disabled while the recognizer is still starting`() {
        assertFalse(
            VoiceModePolicy.micEnabled(
                isModelReady = true,
                isGenerating = false,
                isListening = false,
                isVoiceProcessing = false,
                isStarting = true
            )
        )
    }

    @Test
    fun `recognizer start has a bounded timeout`() {
        assertTrue(VoiceModePolicy.micStartTimeoutMillis() in 2_000L..8_000L)
    }

    @Test
    fun `submitted transcript wait has a bounded timeout`() {
        assertTrue(VoiceModePolicy.turnSubmitTimeoutMillis() in 5_000L..20_000L)
    }

    @Test
    fun `recognizer result wait has a bounded timeout`() {
        assertTrue(VoiceModePolicy.recognitionResultTimeoutMillis() in 4_000L..15_000L)
    }

    @Test
    fun `recognition gives the user up to twelve hundred milliseconds of silence`() {
        val possiblyComplete = VoiceModePolicy.recognitionPossiblyCompleteSilenceMillis()
        val complete = VoiceModePolicy.recognitionCompleteSilenceMillis()
        val minimum = VoiceModePolicy.recognitionMinimumLengthMillis()

        assertTrue(possiblyComplete in 1_000L..1_200L)
        assertTrue(complete in 1_000L..1_200L)
        assertTrue(possiblyComplete <= complete)
        assertTrue(minimum in 500L..2_000L)
    }

    @Test
    fun `pending transcript resumes processing only while generation has not started`() {
        assertTrue(
            VoiceModePolicy.shouldResumePendingProcessing(
                pendingUserTranscript = "What is Kotlin?",
                isGenerating = false
            )
        )
        assertFalse(
            VoiceModePolicy.shouldResumePendingProcessing(
                pendingUserTranscript = "What is Kotlin?",
                isGenerating = true
            )
        )
        assertFalse(
            VoiceModePolicy.shouldResumePendingProcessing(
                pendingUserTranscript = "",
                isGenerating = false
            )
        )
    }

    @Test
    fun `spoken message ids prevent replay after recreation`() {
        assertTrue(VoiceModePolicy.shouldSynthesizeMessage("new", emptySet()))
        assertFalse(VoiceModePolicy.shouldSynthesizeMessage("old", setOf("old")))
    }

    @Test
    fun `waveform amplitude tracks real speaker energy`() {
        assertEquals(0f, VoiceModePolicy.waveformAmplitude(FloatArray(64)), 0.001f)

        val loud = VoiceModePolicy.waveformAmplitude(
            FloatArray(64) { if (it % 2 == 0) 1f else -1f }
        )
        val medium = VoiceModePolicy.waveformAmplitude(
            FloatArray(64) { if (it % 2 == 0) 0.4f else -0.4f }
        )

        assertTrue(loud > 0.9f)
        assertTrue(medium in 0.05f..0.95f)
        assertTrue(loud > medium)
    }

    @Test
    fun `waveform resampling returns the requested number of bars`() {
        val bars = VoiceModePolicy.resampleWaveform(
            samples = floatArrayOf(0f, 0.1f, -0.8f, 0.2f, 0.9f, 0f),
            count = 4
        )

        assertEquals(4, bars.size)
        assertTrue(bars.all { it in 0f..1f })
        assertTrue(bars.max() > 0.5f)
    }

    @Test
    fun `speaker amplitude drives the speaking amplitude`() {
        val quiet = VoiceModePolicy.outputAmplitude(
            micAmplitude = 0f,
            phase = 0.25f,
            isListening = false,
            isSpeaking = true,
            isGenerating = false,
            speakerAmplitude = 0.05f
        )
        val loud = VoiceModePolicy.outputAmplitude(
            micAmplitude = 0f,
            phase = 0.25f,
            isListening = false,
            isSpeaking = true,
            isGenerating = false,
            speakerAmplitude = 0.9f
        )

        assertTrue(loud > quiet)
    }

    @Test
    fun `latest speakable assistant returns newest completed answer not already spoken`() {
        val messages = listOf(
            UiChatMessage(id = "u1", isUser = true, text = "hello"),
            UiChatMessage(id = "a1", isUser = false, text = "old answer", isStreaming = false),
            UiChatMessage(id = "a2", isUser = false, text = "streaming", isStreaming = true),
            UiChatMessage(id = "a3", isUser = false, text = "new answer", isStreaming = false)
        )

        val speakable = VoiceModePolicy.latestSpeakableAssistant(
            messages = messages,
            alreadySpokenMessageIds = setOf("a1")
        )

        assertEquals("a3", speakable?.id)
        assertEquals("new answer", speakable?.text)
    }

    @Test
    fun `latest speakable assistant ignores blank streaming user and already spoken`() {
        val messages = listOf(
            UiChatMessage(id = "u1", isUser = true, text = "hello"),
            UiChatMessage(id = "a1", isUser = false, text = " ", isStreaming = false),
            UiChatMessage(id = "a2", isUser = false, text = "streaming", isStreaming = true)
        )

        assertNull(
            VoiceModePolicy.latestSpeakableAssistant(
                messages = messages,
                alreadySpokenMessageIds = emptySet()
            )
        )
        assertNull(
            VoiceModePolicy.latestSpeakableAssistant(
                messages = listOf(UiChatMessage(id = "a1", isUser = false, text = "answer")),
                alreadySpokenMessageIds = setOf("a1")
            )
        )
    }

    @Test
    fun `transcript is trimmed before sending`() {
        assertEquals("hello", VoiceModePolicy.normalizeTranscript(" hello "))
        assertEquals("", VoiceModePolicy.normalizeTranscript("   "))
    }

    @Test
    fun `speaking the newest answer never replays an older answer`() {
        val messages = listOf(
            UiChatMessage(id = "u1", isUser = true, text = "first"),
            UiChatMessage(id = "a1", isUser = false, text = "old answer"),
            UiChatMessage(id = "u2", isUser = true, text = "second"),
            UiChatMessage(id = "a2", isUser = false, text = "new answer")
        )

        assertEquals(
            "a2",
            VoiceModePolicy.latestSpeakableAssistant(messages, emptySet())?.id
        )
        assertNull(
            VoiceModePolicy.latestSpeakableAssistant(messages, setOf("a2"))
        )
    }

    @Test
    fun `no speakable answer while the newest message is a user question`() {
        val messages = listOf(
            UiChatMessage(id = "a1", isUser = false, text = "old answer"),
            UiChatMessage(id = "u2", isUser = true, text = "new question")
        )

        assertNull(
            VoiceModePolicy.latestSpeakableAssistant(messages, emptySet())
        )
    }

    @Test
    fun `rms db maps to a bounded wave amplitude`() {
        assertEquals(0f, VoiceModePolicy.amplitudeFraction(-20f), 0.001f)
        assertEquals(0f, VoiceModePolicy.amplitudeFraction(-2f), 0.001f)
        assertEquals(1f, VoiceModePolicy.amplitudeFraction(10f), 0.001f)
        assertTrue(VoiceModePolicy.amplitudeFraction(4f) in 0.45f..0.55f)
    }

    @Test
    fun `wave bars stay bounded and get taller with voice amplitude`() {
        val silent = (0 until 24).map {
            VoiceModePolicy.waveBarFraction(it, 24, phase = 0.2f, amplitude = 0f)
        }
        val loud = (0 until 24).map {
            VoiceModePolicy.waveBarFraction(it, 24, phase = 0.2f, amplitude = 1f)
        }

        assertTrue(silent.all { it in 0f..1f })
        assertTrue(loud.all { it in 0f..1f })
        assertTrue(loud.max() > silent.max())
        assertTrue(loud.average() > silent.average())
    }

    @Test
    fun `short speech stays one chunk`() {
        assertEquals(listOf("Hello there."), VoiceModePolicy.speechChunks("Hello  there."))
        assertEquals(emptyList<String>(), VoiceModePolicy.speechChunks("   "))
    }

    @Test
    fun `long speech is split at sentence boundaries under the limit`() {
        val sentence = "This sentence is here to make the answer long enough to chunk."
        val text = (1..20).joinToString(" ") { sentence }
        val chunks = VoiceModePolicy.speechChunks(text, maxLength = 120)

        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 120 })
        assertEquals(
            text.replace(Regex("\\s+"), " ").trim(),
            chunks.joinToString(" ").replace(Regex("\\s+"), " ").trim()
        )
    }

    @Test
    fun `pill heights stay within bounds and center is taller in idle`() {
        val idlePills = VoiceModePolicy.pillHeights(
            amplitude = 0f,
            phase = 0.5f,
            isListening = false,
            isSpeaking = false,
            isGenerating = false
        )
        assertTrue(idlePills.left in 0.1f..1.0f)
        assertTrue(idlePills.center in 0.1f..1.0f)
        assertTrue(idlePills.right in 0.1f..1.0f)
        assertTrue(idlePills.center > idlePills.left)
        assertTrue(idlePills.center > idlePills.right)
    }

    @Test
    fun `pill heights scale with listening amplitude`() {
        val quietPills = VoiceModePolicy.pillHeights(
            amplitude = 0.1f,
            phase = 0.5f,
            isListening = true,
            isSpeaking = false,
            isGenerating = false
        )
        val loudPills = VoiceModePolicy.pillHeights(
            amplitude = 0.9f,
            phase = 0.5f,
            isListening = true,
            isSpeaking = false,
            isGenerating = false
        )
        assertTrue(loudPills.center > quietPills.center)
    }

    @Test
    fun `outputAmplitude provides animated amplitude when speaking or generating`() {
        val listeningAmp = VoiceModePolicy.outputAmplitude(
            micAmplitude = 0.8f,
            phase = 0.5f,
            isListening = true,
            isSpeaking = false,
            isGenerating = false
        )
        val speakingAmp = VoiceModePolicy.outputAmplitude(
            micAmplitude = 0f,
            phase = 0.5f,
            isListening = false,
            isSpeaking = true,
            isGenerating = false
        )
        val generatingAmp = VoiceModePolicy.outputAmplitude(
            micAmplitude = 0f,
            phase = 0.5f,
            isListening = false,
            isSpeaking = false,
            isGenerating = true
        )
        val idleAmp = VoiceModePolicy.outputAmplitude(
            micAmplitude = 0f,
            phase = 0.5f,
            isListening = false,
            isSpeaking = false,
            isGenerating = false
        )

        assertEquals(0.8f, listeningAmp, 0.001f)
        assertTrue(speakingAmp > 0.2f)
        assertTrue(generatingAmp > 0.1f)
        assertTrue(idleAmp in 0.05f..0.2f)
    }

    @Test
    fun `speaking waveform responds to spoken word pulses`() {
        val first = VoiceModePolicy.outputAmplitude(
            micAmplitude = 0f,
            phase = 0.25f,
            isListening = false,
            isSpeaking = true,
            isGenerating = false,
            speechPulse = 0f
        )
        val second = VoiceModePolicy.outputAmplitude(
            micAmplitude = 0f,
            phase = 0.25f,
            isListening = false,
            isSpeaking = true,
            isGenerating = false,
            speechPulse = 1f
        )

        assertTrue(first in 0f..1f)
        assertTrue(second in 0f..1f)
        assertTrue(kotlin.math.abs(first - second) > 0.02f)
    }

    @Test
    fun `tapping while speaking and generating stops the whole response`() {
        assertEquals(
            VoiceToggleAction.STOP_RESPONSE,
            VoiceModePolicy.toggleAction(
                isStartingSpeech = false, isSpeaking = true, isListening = false, isGenerating = true
            )
        )
    }

    @Test
    fun `tapping while only generating stops the response`() {
        assertEquals(
            VoiceToggleAction.STOP_RESPONSE,
            VoiceModePolicy.toggleAction(false, false, false, true)
        )
    }

    @Test
    fun `tapping resolves the other states`() {
        assertEquals(VoiceToggleAction.CANCEL_SPEECH_START, VoiceModePolicy.toggleAction(true, false, false, false))
        assertEquals(VoiceToggleAction.STOP_LISTENING, VoiceModePolicy.toggleAction(false, false, true, false))
        assertEquals(VoiceToggleAction.START_LISTENING, VoiceModePolicy.toggleAction(false, false, false, false))
    }

    @Test
    fun `silenced message is never synthesized again`() {
        val spoken = VoiceModePolicy.silence(emptySet(), "m1")

        assertFalse(VoiceModePolicy.shouldSynthesizeMessage("m1", spoken))
        assertTrue(VoiceModePolicy.shouldSynthesizeMessage("m2", spoken))
    }

    @Test
    fun `silencing with no message changes nothing`() {
        assertEquals(setOf("a"), VoiceModePolicy.silence(setOf("a"), null))
    }

    @Test
    fun `long text is split into short caption-sized pieces`() {
        val sentence = "word ".repeat(80).trim()

        val pieces = VoiceModePolicy.speechChunks(sentence, VoiceModePolicy.MAX_SPOKEN_PIECE_CHARS)

        assertTrue(pieces.size > 1)
        assertTrue(pieces.all { it.length <= VoiceModePolicy.MAX_SPOKEN_PIECE_CHARS })
    }

    @Test
    fun `model chip sits 16dp below the system area`() {
        assertEquals(16, VoiceModePolicy.CHIP_TOP_PADDING_DP)
    }

    @Test
    fun `ring bars stay in range`() {
        for (amp in listOf(0f, 0.3f, 1f)) {
            for (i in 0 until 48) {
                val v = VoiceModePolicy.ringBarFraction(i, 48, phase = 0.37f, amplitude = amp)
                assertTrue("amp=$amp i=$i v=$v", v in 0f..1f)
            }
        }
    }

    @Test
    fun `silent ring rests at a small even floor`() {
        val bars = List(48) { VoiceModePolicy.ringBarFraction(it, 48, 0.6f, 0f) }

        assertTrue(bars.all { it > 0f && it <= 0.15f })
        assertEquals(bars.first(), bars.last(), 0.0001f)
    }

    @Test
    fun `louder input makes the ring taller on average`() {
        fun mean(amp: Float) = List(48) { VoiceModePolicy.ringBarFraction(it, 48, 0.2f, amp) }.average()

        assertTrue(mean(0.9f) > mean(0.3f))
        assertTrue(mean(0.3f) > mean(0f))
    }

    @Test
    fun `ring bars join up seamlessly around the circle`() {
        val first = VoiceModePolicy.ringBarFraction(0, 48, 0.4f, 0.8f)
        val wrapped = VoiceModePolicy.ringBarFraction(48, 48, 0.4f, 0.8f)

        assertEquals(first, wrapped, 0.0001f)
    }

    @Test
    fun `ring bars move as the phase advances`() {
        val a = VoiceModePolicy.ringBarFraction(5, 48, 0.1f, 0.8f)
        val b = VoiceModePolicy.ringBarFraction(5, 48, 0.4f, 0.8f)

        assertTrue(kotlin.math.abs(a - b) > 0.02f)
    }

    @Test
    fun `idle blobs stay inside the unit square`() {
        for (index in 0 until 3) {
            for (step in 0..40) {
                val (x, y) = VoiceModePolicy.idleBlobOffset(index, step / 40f)
                assertTrue("i=$index step=$step x=$x", x in -1f..1f)
                assertTrue("i=$index step=$step y=$y", y in -1f..1f)
            }
        }
    }

    @Test
    fun `idle blobs loop seamlessly so the animation never jumps`() {
        for (index in 0 until 3) {
            val start = VoiceModePolicy.idleBlobOffset(index, 0f)
            val end = VoiceModePolicy.idleBlobOffset(index, 1f)
            assertEquals(start.first, end.first, 0.0001f)
            assertEquals(start.second, end.second, 0.0001f)
        }
    }

    @Test
    fun `idle blobs follow different paths`() {
        val a = VoiceModePolicy.idleBlobOffset(0, 0.3f)
        val b = VoiceModePolicy.idleBlobOffset(1, 0.3f)
        val c = VoiceModePolicy.idleBlobOffset(2, 0.3f)

        assertTrue(a != b && b != c && a != c)
    }

    @Test
    fun `idle blobs move over time`() {
        val a = VoiceModePolicy.idleBlobOffset(0, 0.1f)
        val b = VoiceModePolicy.idleBlobOffset(0, 0.35f)

        assertTrue(kotlin.math.abs(a.first - b.first) + kotlin.math.abs(a.second - b.second) > 0.1f)
    }
}
