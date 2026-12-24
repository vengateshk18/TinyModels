package com.ai.tinymodels.feature.server.relay

import org.junit.Assert.*
import org.junit.Test

class PersonalRelayTest {
    private val token = "Ab8_".repeat(10)

    @Test fun rejectNestedFramesBeforeInvokingTheRecursiveAndroidJsonParser() {
        assertFalse(isFlatFrame("""{"type":"request","bad":[[[[]]]]}"""))
        assertFalse(isFlatFrame("""{"type":"request","bad":{}}"""))
        assertTrue(isFlatFrame("""{"type":"request","body":"W10="}"""))
        assertFalse(isFlatFrame("{" + "a".repeat(96 * 1024) + "}"))
    }

    @Test fun requirePrivateHttpsSetupLinkWithoutCredentialsOrPath() {
        assertTrue(isValidRelayUrl("https://relay.example:8443/#$token"))
        assertTrue(isValidRelayUrl("https://relay.example#$token"))
        listOf(
            "http://relay.example/#$token", "https://user:pass@relay.example/#$token",
            "https://relay.example/?token=secret#$token", "https://relay.example/other#$token",
            "https://relay.example/#short", "https://relay.example/#$token%0A",
            "https://relay.example:0/#$token", "https://relay.example:99999/#$token",
            "https://relay.example/../#$token", "https://relay.example/#$token#again"
        ).forEach { assertFalse(it, isValidRelayUrl(it)) }
    }
}
