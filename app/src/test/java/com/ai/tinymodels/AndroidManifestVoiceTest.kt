package com.ai.tinymodels

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Android 11 package visibility hides speech-recognition services from apps
 * that do not opt in through a `<queries>` element. Without this the
 * SpeechRecognizer can be reported as unavailable even though the device has
 * a recognizer installed.
 */
class AndroidManifestVoiceTest {

    @Test
    fun `manifest opts into speech recognition service visibility`() {
        val manifest = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        ).firstOrNull { it.isFile } ?: error("AndroidManifest.xml not found")

        val text = manifest.readText()
        assertTrue("missing <queries> block", text.contains("<queries>"))
        assertTrue(
            "missing RecognitionService query",
            text.contains("android.speech.RecognitionService")
        )
    }
}
