package com.ai.tinymodels.feature.server

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ServerGuideReadabilityTest {
    private val root = File("src/main/java/com/ai/tinymodels/feature/server")

    @Test fun setupShowsExactlyTheAuthenticatedCommandItCopies() {
        val setup = root.resolve("ServerGuideSections.kt").readText()
        assertTrue("Show the complete command, not a short unauthenticated preview",
            "GuideCode(firstRequest" in setup && "firstRequest, copy" in setup)
    }

    @Test fun apiSeparatesRunnableCommandAndResponseAndExplainsEachEndpoint() {
        val api = root.resolve("ServerGuideApi.kt").readText()
        assertTrue("Some clients must be saved before running the command",
            "server_guide_save_program_first" in api)
        assertTrue("Keep example responses explicit and distinct from live output",
            "server_guide_example_response" in api)
        assertTrue("Describe what to look for in streamed replies", "server_guide_read_stream" in api)
    }
}
