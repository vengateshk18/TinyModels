package com.ai.tinymodels.core.common

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import org.w3c.dom.Node

class StringResourceLayoutTest {
    private val resourceRoot = File("src/main/res")
    private val locales = listOf("", "-de", "-es", "-fr", "-hi", "-ja", "-ru", "-ta")
    private val sections = mapOf(
        "strings_home.xml" to setOf("common_cancel", "onboarding_privacy_title"),
        "strings_chats.xml" to setOf("chat_tab_title", "chat_activity_title", "voice_config_title"),
        "strings_models.xml" to setOf("models_title", "model_import_invalid_file_type"),
        "strings_games.xml" to setOf("games_title", "games_setup_how_to_play"),
        "strings_discovery.xml" to setOf("discover_title", "discover_digest_title", "today_paper_title"),
        "strings_settings.xml" to setOf("settings_title", "settings_icon_christmas", "app_lock_title", "server_title"),
        "strings_collections.xml" to setOf("collections_title", "collections_finding", "collections_load_more")
    )

    @Test
    fun `every supported locale has only the feature string files`() {
        for (locale in locales) {
            val dir = resourceRoot.resolve("values$locale")
            val actual = dir.listFiles().orEmpty().filter { file ->
                file.extension == "xml" && parse(file).any {
                    it is Element && it.tagName in setOf("string", "plurals", "string-array")
                }
            }.map(File::getName).toSet()
            assertEquals(dir.name, sections.keys, actual)
        }
    }

    @Test
    fun `feature files keep related copy together with section comments`() {
        for (locale in locales) {
            for ((filename, expected) in sections) {
                val file = resourceRoot.resolve("values$locale/$filename")
                assertTrue("Missing ${file.path}", file.isFile)
                val nodes = parse(file)
                val defined = nodes.filterIsInstance<Element>().map { it.getAttribute("name") }.toSet()
                assertTrue("${file.path} is missing ${expected - defined}", defined.containsAll(expected))
                assertTrue("${file.path} needs section comments", nodes.count { it.nodeType == Node.COMMENT_NODE } > 1)
            }
        }
    }

    private fun parse(file: File): List<Node> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement.childNodes
        return (0 until nodes.length).map(nodes::item)
    }
}
