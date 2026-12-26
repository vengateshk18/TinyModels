package com.ai.tinymodels.feature.chat.voice

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceModeRecoveryEntryTest {
    private val root = File("src/main/java/com/ai/tinymodels")
    private val voice = root.resolve("feature/chat/voice/VoiceModeScreen.kt")

    @Test fun speechChecksTheRequestedLanguageBeforeStarting() {
        assertTrue(voice.readText().contains("checkRecognitionSupport("))
    }

    @Test fun bothMicrophoneEntriesUseThePermissionRecoveryFlow() {
        for (file in listOf(voice, root.resolve("feature/chat/ChatRoomScreen.kt"))) {
            assertTrue(file.name, file.readText().contains("rememberMicPermission"))
        }
    }

    @Test fun tinyRepresentsTheCurrentVoiceActivity() {
        assertTrue(root.resolve("feature/chat/voice/VoiceAdaptiveBody.kt").readText().contains("VoiceCharacter("))
    }

    @Test fun replyLanguageSheetSearchesTheLanguageCatalog() {
        assertTrue(root.resolve("feature/chat/components/ReplyLanguagePicker.kt").readText().contains("ReplyLanguage.search("))
    }

    @Test fun voiceDownloadCanBePausedAndExplicitlyDiscarded() {
        val picker = root.resolve("feature/chat/voice/VoicePickerSheet.kt").readText()
        assertTrue(picker.contains("pauseNatural"))
        assertTrue(picker.contains("discardNatural"))
    }

    @Test fun naturalVoiceWarmsOnlyAfterTheModelIsReady() {
        assertTrue(voice.readText().contains("LaunchedEffect(natural, isModelReady)"))
    }

    @Test fun playbackUsesMemoryAndPreparesTheFollowingClip() {
        val queue = root.resolve("feature/chat/voice/VoiceTtsPlaybackQueue.kt").readText()
        assertTrue(queue.contains("MediaDataSource"))
        assertTrue(queue.contains("prepareAsync()"))
        assertTrue(queue.contains("private var upcoming"))
    }

    @Test fun recreationResumesFromCompletedAudioInsteadOfSynthesizedText() {
        val screen = voice.readText()
        assertTrue(screen.contains("ttsPlayback.onClipCompleted ="))
        assertTrue(!screen.contains("savedTtsConsumedOffset = chunker.consumedOffset()"))
    }

    @Test fun aReplyCannotStartTheMicrophoneFromTheBackground() {
        val start = voice.readText().substringAfter("fun startListening(retrying: Boolean = false)")
            .substringBefore("fun cancelSpeechStart()")
        assertTrue(start.contains("lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)"))
    }

    @Test fun phoneTtsServiceIsDiscoverable() {
        assertTrue(File("src/main/AndroidManifest.xml").readText().contains("android.intent.action.TTS_SERVICE"))
    }
}
