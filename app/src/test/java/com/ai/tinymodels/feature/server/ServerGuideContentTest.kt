package com.ai.tinymodels.feature.server

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ServerGuideContentTest {
    private val dir = listOf(File("../docs/server-guide"), File("docs/server-guide")).first { it.isDirectory }
    private val guide = ServerGuideContent.read { dir.resolve(it).readText() }

    @Test fun bothRenderersUseTheSameReferenceAndFourRunnableExamples() {
        assertEquals(listOf("quickstart","connection-modes","api-reference","code-examples","troubleshooting"),guide.sections.map { it.id })
        assertEquals(listOf("curl","python","node","go"),guide.languages.map { it.id })
        assertEquals(listOf("list","model","chat","stream"),guide.commands.map { it.id })
        guide.languages.forEach { assertEquals(dir.resolve(it.file).readText(),it.source) }
        val ref = guide.sections.single { it.id == "api-reference" }
        assertTrue(ref.blocks.any { it.anchor == "chat-completions" })
    }
    @Test fun onlySafeClientDetailsAreInsertedAndKeysStayEnvironmentReferences() {
        val snippets = guide.snippets("https://example.net/client-session/v1","local.Q4_K_M-id")
        assertTrue(snippets.getValue("setup").contains("https://example.net/client-session/v1"))
        assertTrue(snippets.getValue("pick").contains("local.Q4_K_M-id"))
        assertTrue(snippets.getValue("quick").contains("\$TINYMODELS_API_KEY"))
        listOf("https://host/v1#private-setup-token","https://user:private-setup-token@host/v1","https://host/v1?private-setup-token","https://host/'private-setup-token'/v1")
            .forEach { assertFalse(guide.snippets(it,"bad'command").values.joinToString().contains("private-setup-token")) }
        assertFalse(guide.snippets(null,"bad'command").getValue("pick").contains("bad'command"))
    }

    @Test fun sampleChatBodyShowsTheSelectedModeAndPreservesTheMessage() {
        val source = guide.sections.single { it.id == "api-reference" }
            .blocks.single { it.anchor == "chat-completions" }.code
        for (stream in listOf(false, true)) {
            val body = org.json.JSONObject(chatRequestBody(source, stream))
            assertEquals(stream, body.getBoolean("stream"))
            assertEquals("example-model-id", body.getString("model"))
            assertEquals(org.json.JSONObject(source).getJSONArray("messages").toString(),
                body.getJSONArray("messages").toString())
        }
    }

    @Test fun everythingClientsCanUseIsExplainedWithARequestThatTheServerAccepts() {
        val blocks = guide.sections.single { it.id == "api-reference" }.blocks
        val example = { anchor: String -> blocks.single { it.anchor == anchor }.code.substringAfter("-d '").substringBeforeLast("'") }
        com.ai.tinymodels.feature.server.api.ExtrasCodec.picture(example("images"))
        com.ai.tinymodels.feature.server.api.ExtrasCodec.speech(example("speech"))
        com.ai.tinymodels.feature.server.api.ExtrasCodec.embedding(example("embeddings"))
        val ids = setOf("example-model-id")
        assertEquals(1, com.ai.tinymodels.feature.server.api.ChatCodec.parse(example("photos"), ids).request.messages.single().photos.size)
        val tools = com.ai.tinymodels.feature.server.api.ChatCodec.parse(example("tools"), ids).request
        assertEquals("weather", tools.tools.single().name)
        assertTrue(tools.thinking)
    }

    @Test fun theGuideDoesNotPromiseTheOldLimits() {
        val text = dir.resolve("guide.json").readText()
        for (old in listOf("30 minutes", "text-only", "No images, tools")) assertFalse(old, text.contains(old))
    }
}
