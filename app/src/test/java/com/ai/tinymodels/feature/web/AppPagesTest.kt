package com.ai.tinymodels.feature.web

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppPagesTest {
    private val hf = "https://huggingface.co"

    @Test fun `a model link opens the model page where it can be downloaded`() {
        val model = AppPage.Model("unsloth/Qwen3.5-4B-GGUF")
        for (it in listOf("", "/", "?library=llama.cpp", "#files", "/tree/main", "/blob/main/model.gguf", "/resolve/main/model.gguf?download=true"))
            assertEquals(it, model, appPage("$hf/unsloth/Qwen3.5-4B-GGUF$it"))
        assertEquals(model, appPage("http://www.huggingface.co/unsloth/Qwen3.5-4B-GGUF"))
        assertEquals(model, appPage("https://hf.co/unsloth/Qwen3.5-4B-GGUF"))
    }

    @Test fun `papers and blogs open in the app's own readers`() {
        assertEquals(AppPage.Paper("2512.01234"), appPage("$hf/papers/2512.01234"))
        assertEquals(AppPage.Paper("2512.01234"), appPage("$hf/papers/2512.01234v2"))
        assertEquals(AppPage.Blog("gemma"), appPage("$hf/blog/gemma"))
        assertEquals(AppPage.Blog("google/gemma-post"), appPage("$hf/blog/google/gemma-post?x=1"))
        for (it in listOf("/papers", "/papers/trending", "/papers/date/2026-12-30", "/blog")) assertEquals(it, AppPage.Discover, appPage(hf + it))
    }

    @Test fun `arXiv papers open in the PDF reader`() {
        for (it in listOf("/abs/2512.01234v2", "/pdf/2512.01234v2", "/pdf/2512.01234v2.pdf", "/html/2512.01234v2"))
            assertEquals(it, AppPage.PaperPdf("2512.01234v2"), appPage("https://arxiv.org$it"))
        assertEquals(AppPage.Web("https://arxiv.org/abs/cs/0101001"), appPage("https://arxiv.org/abs/cs/0101001"))
    }

    @Test fun `collections and the model list open their screens`() {
        assertEquals(AppPage.Collection("google/gemma-3-67c6c6f89c4f76621268bb6d"), appPage("$hf/collections/google/gemma-3-67c6c6f89c4f76621268bb6d"))
        assertEquals(AppPage.Models, appPage("$hf/models?search=qwen"))
    }

    @Test fun `every other page opens as a web page and is never mistaken for a model`() {
        for (it in listOf("/datasets/a/b", "/spaces/a/b", "/docs/hub", "/settings/profile", "/google", "/", "/learn/agents-course", "/a/b/discussions/1", "/a/b/commit/x"))
            assertEquals(it, AppPage.Web(hf + it), appPage(hf + it))
        assertEquals(AppPage.Web("https://huggingface.co.evil.com/a/b"), appPage("https://huggingface.co.evil.com/a/b"))
        assertEquals(AppPage.Web("https://github.com/a/b"), appPage("https://github.com/a/b"))
    }

    @Test fun `unsafe links from other apps are ignored`() {
        for (it in listOf("javascript:alert(1)", "file:///data/x", "mailto:a@b.c", "https://huggingface.co@evil.com/a/b", "", "hello")) assertNull(it, appPage(it))
    }

    @Test fun `a shared message is searched for its link`() {
        assertEquals("$hf/a/b", linkIn("Look at this model! $hf/a/b."))
        assertEquals("$hf/a/b", linkIn("($hf/a/b)\nnice"))
        assertEquals("$hf/a/b", linkIn("$hf/a/b"))
        assertNull(linkIn("no link here"))
        assertNull(linkIn(null))
    }

    @Test fun `the phone offers the app for these sites and for shared links`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val entry = manifest.substringAfter(".feature.web.LinkEntryActivity\"").substringBefore("</activity>")
        for (host in LINK_HOSTS) assertTrue(host, entry.contains("android:host=\"$host\""))
        assertTrue(entry.contains("android.intent.action.VIEW") && entry.contains("category.BROWSABLE"))
        assertTrue(entry.contains("android.intent.action.SEND") && entry.contains("text/plain"))
        assertFalse("only a site's owner can verify it", entry.contains("autoVerify"))
    }

    @Test fun `opening in the browser can never come back to the app`() {
        val opener = File("src/main/java/com/ai/tinymodels/feature/web/LinkOpener.kt").readText()
        assertTrue(opener.substringAfter("fun openInBrowser").substringBefore("\n}\n").contains("selector"))
        assertTrue(File("src/main/java/com/ai/tinymodels/feature/web/DeepLinkScreen.kt").readText().contains("{ openInBrowser(context, url) }"))
    }
}
