package com.ai.tinymodels.feature.chat.voice

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceWaveformEntryPointTest {
    @Test fun chatComposerAndChatListShareTheVoiceModeWaveform() {
        val chat = File("src/main/java/com/ai/tinymodels/feature/chat")
        val composer = chat.resolve("components/ChatComposerSurface.kt").readText()
        val chatList = chat.resolve("ChatTabScreen.kt").readText()
        assertTrue(Regex("""ComposerAction\.VOICE\s*->\s*AnimatedVoiceModeWaveform\(""").containsMatchIn(composer))
        assertTrue("AnimatedVoiceModeWaveform(" in chatList)
    }
}
