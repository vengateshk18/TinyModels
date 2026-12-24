package com.ai.tinymodels.feature.onboarding

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Content contract for the first-run intro: it must explain real, shipped
 * features — and never oversell them.
 *
 * The copy lives in `app/src/main/res/values/strings_home.xml`; unit
 * tests run with the app module as cwd, so this test reads the English
 * resource file directly instead of asserting on Android types.
 */
class OnboardingContentTest {

    private fun loadEnglish(): Map<String, String> {
        val file = File("src/main/res/values/strings_home.xml")
        assertTrue("strings_home.xml not found at ${file.absolutePath}", file.exists())
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        return (0 until nodes.length).associate { i ->
            val node = nodes.item(i)
            node.attributes.getNamedItem("name").nodeValue to node.textContent.trim()
        }.filterKeys { it.startsWith("onboarding_") }
    }

    private data class ExpectedPage(
        val id: String,
        val titleKey: String,
        val bodyKey: String,
        val art: OnboardingArt
    )

    private val expected = listOf(
        ExpectedPage("private", "onboarding_privacy_title", "onboarding_privacy_body", OnboardingArt.PRIVACY),
        ExpectedPage("ask", "onboarding_ask_title", "onboarding_ask_body", OnboardingArt.ASK),
        ExpectedPage("create", "onboarding_create_title", "onboarding_create_body", OnboardingArt.CREATE),
        ExpectedPage("play", "onboarding_play_title", "onboarding_play_body", OnboardingArt.PLAY),
        ExpectedPage("start", "onboarding_start_title", "onboarding_start_body", OnboardingArt.START)
    )

    @Test
    fun `the tour never has more than five pages and follows a story`() {
        assertTrue("at most 5 pages, got ${OnboardingPages.pages.size}", OnboardingPages.pages.size <= 5)
        assertEquals(expected.map { it.id }, OnboardingPages.pages.map { it.id })
    }

    @Test
    fun `pictures are only promised where Image Studio exists`() {
        assertEquals(OnboardingPages.pages, OnboardingPages.shown(imageStudio = true))
        assertEquals(listOf("private", "ask", "play", "start"), OnboardingPages.shown(imageStudio = false).map { it.id })
    }

    @Test
    fun `the new features are all told`() {
        val all = loadEnglish().values.joinToString(" ").lowercase()
        for (feature in listOf("voice", "photo", "picture", "game", "paper", "app server", "offline", "widget", "language", "theme")) assertTrue(feature, feature in all)
    }

    @Test
    fun `features of the next release are not promised yet`() {
        val all = loadEnglish().values.joinToString(" ").lowercase()
        for (later in listOf("chess", "document", "tiny!", "outfit", "puzzle")) assertFalse(later, later in all)
    }

    @Test
    fun `texts stay short enough to read while swiping`() {
        val english = loadEnglish()
        for (page in expected) {
            assertTrue(page.id, english.getValue(page.titleKey).length <= 34)
            assertTrue("${page.id}: ${english.getValue(page.bodyKey).length}", english.getValue(page.bodyKey).length in 40..150)
        }
    }

    @Test
    fun `every page maps to its resource keys`() {
        OnboardingPages.pages.zip(expected).forEach { (page, e) ->
            assertEquals(e.id, page.id)
            assertEquals(e.art, page.art)
        }
    }

    @Test
    fun `every page has a real explanation in the English copy`() {
        val res = loadEnglish()
        OnboardingPages.pages.zip(expected).forEach { (page, e) ->
            val title = res[e.titleKey]
            val body = res[e.bodyKey]
            assertTrue("${page.id} needs a title", !title.isNullOrBlank())
            assertTrue("${page.id} body is too short", (body?.length ?: 0) >= 40)
        }
    }

    @Test
    fun `pages are distinct`() {
        val pages = OnboardingPages.pages
        assertEquals(pages.size, pages.map { it.id }.toSet().size)
        assertEquals(pages.size, pages.map { it.art }.toSet().size)
    }

    @Test
    fun `copy covers language theme and widget in the updated tour`() {
        val res = loadEnglish()
        val all = res.values.joinToString(" ").lowercase()
        assertTrue("language should be explained", "language" in all)
        assertTrue("theme/colors should be explained", "theme" in all || "color" in all)
        assertTrue("widget should be explained", "widget" in all)
    }

    @Test
    fun `copy never promises unimplemented features`() {
        val banned = listOf("gguf", "llama.cpp", "cloud sync", "subscription")
        val res = loadEnglish()
        banned.forEach { term ->
            res.values.forEach { text ->
                assertTrue(
                    "'$term' is not shipped and must not be promised: $text",
                    term !in text.lowercase()
                )
            }
        }
    }
}
