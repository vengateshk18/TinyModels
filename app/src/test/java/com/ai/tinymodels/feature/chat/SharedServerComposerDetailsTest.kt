package com.ai.tinymodels.feature.chat

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedServerComposerDetailsTest {
    private val feature = File("src/main/java/com/ai/tinymodels/feature")
    private fun source(path: String) = feature.resolve(path).readText()

    @Test fun queueStatusIsVisibleBeforeAReplyBubbleExists() {
        assertTrue("Room uses the queued header phase",
            "HeaderPhase.QUEUED" in source("chat/components/ChatRoomTopBar.kt"))
        assertTrue("Standalone chat shows the queued reply next to the composer",
            "headerPhase(uiState, searching = false) == HeaderPhase.QUEUED" in source("chat/ChatScreen.kt"))
        assertTrue("Voice uses the same phase as chat",
            "HeaderPhase.QUEUED" in source("chat/voice/VoiceConfiguration.kt"))
    }

    @Test fun standaloneComposerDoesNotClearBeforeAdmission() {
        assertTrue("Only clear the submitted draft in the acceptance callback",
            "onSubmit = onSubmit" in source("chat/ChatScreen.kt"))
    }

    @Test fun voiceStopRetiresTheTranscriptBeforeCancelling() {
        val stop = source("chat/voice/VoiceModeScreen.kt").substringAfter("VoiceToggleAction.STOP_RESPONSE ->")
        val clear = stop.indexOf("clearSubmittedTranscript()")
        val cancel = stop.indexOf("ChatEvent.CancelGeneration")
        assertTrue("An intentionally cancelled prompt must not be offered as a retry", clear in 0 until cancel)
        assertTrue("A generation Stop must not be announced as Start listening",
            "isGenerating -> R.string.chat_stop_generating_content_description" in source("chat/voice/VoiceModeScreen.kt"))
    }

    @Test fun homeKeepsItsLinkWithoutClaimingAnExpiredSessionIsActive() {
        assertTrue("Capsule opens Server Detail", "HomeServerCapsule(onClick = onOpenServer)" in source("home/HomeScreen.kt"))
        assertTrue("The countdown must not leave the capsule visually active at zero",
            "R.string.server_stopping" in source("home/HomeServerCapsule.kt").substringAfter("val status =")
                .substringBefore("when (state)"))
    }
}
