package com.ai.tinymodels.feature.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageStateTest {
    private val page = PageState("https://a.com")

    @Test fun `a page loads and is shown`() {
        val loading = page.started("https://a.com/x").progressed(140)
        assertEquals(100, loading.progress)
        assertEquals("https://a.com/x", loading.url)
        assertTrue(loading.loading)
        val done = loading.finished()
        assertTrue(done.shown)
        assertFalse(done.loading)
    }

    @Test fun `a page is shown as soon as it is drawn`() {
        val drawn = page.started("https://a.com").drawn()
        assertTrue(drawn.shown && drawn.loading)
        assertFalse(page.failed(PageFailure.SERVER).drawn().shown)
    }

    @Test fun `finishing after a failure keeps the failure`() {
        val failed = page.failed(PageFailure.OFFLINE).finished()
        assertEquals(PageFailure.OFFLINE, failed.failure)
        assertFalse(failed.shown || failed.loading)
        assertNull(failed.started("https://a.com").failure)
    }

    @Test fun `real error answers become error screens and a site's own check stays visible`() {
        assertEquals(PageFailure.NOT_FOUND, page.answered(404).failure)
        assertEquals(PageFailure.NOT_FOUND, page.answered(410).failure)
        assertEquals(PageFailure.SERVER, page.answered(500).failure)
        for (code in listOf(401, 403, 429, 503)) assertNull(page.answered(code).failure)
    }

    @Test fun `an error answer survives the page start that Android reports after it`() {
        val url = "https://a.com/gone"
        val gone = page.answered(404, url).started(url).drawn().finished()
        assertEquals(PageFailure.NOT_FOUND, gone.failure)
        assertFalse(gone.loading || gone.shown)
        assertNull("another page starts clean", page.answered(404, url).started("https://a.com").failure)
        assertNull("and so does trying again", gone.retried().failure)
        assertNull(gone.retried().started(url).failure)
    }

    @Test fun `titles come from the page but never an address or an error page`() {
        assertEquals("Moon", page.titled(" Moon ").title)
        assertEquals("Moon", page.titled("Moon").titled("  ").title)
        assertEquals("Moon", page.titled("Moon").titled("https://a.com/x").title)
        assertEquals("Moon", page.titled("Moon").titled("a.com/x").title)
        assertEquals("Moon", page.titled("Moon").failed(PageFailure.OFFLINE).titled("Webpage not available").title)
    }

    @Test fun `a file is offered and the page under it comes back`() {
        val file = LinkFile("https://a.com/m.gguf", "m.gguf", 5)
        val offered = page.finished().offered(file).finished()
        assertEquals(file, offered.file)
        assertFalse(offered.loading)
        assertTrue(offered.backToPage().shown)
        assertNull(offered.backToPage().file)
    }

    @Test fun `only an offline page retries by itself`() {
        assertTrue(page.failed(PageFailure.OFFLINE).retriesWhen(online = true))
        assertFalse(page.failed(PageFailure.OFFLINE).retriesWhen(online = false))
        assertFalse(page.failed(PageFailure.SERVER).retriesWhen(online = true))
        assertFalse(page.finished().retriesWhen(online = true))
    }

    @Test fun `coming back online keeps trying because the phone says online before it is`() {
        var state = page.failed(PageFailure.OFFLINE)
        assertEquals("the first try is at once", 0L, state.retryDelayMs)
        repeat(5) {
            state = state.retried().started("https://a.com").failed(PageFailure.UNREACHABLE)
            assertEquals("try ${it + 1}", PageFailure.OFFLINE, state.failure)
            assertTrue(state.retriesWhen(online = true) && state.retryDelayMs > 0)
        }
        state = state.retried().failed(PageFailure.UNREACHABLE)
        assertEquals("then the site itself is the problem", PageFailure.UNREACHABLE, state.failure)
        assertFalse(state.retriesWhen(online = true))
        val opened = page.failed(PageFailure.OFFLINE).retried().finished()
        assertEquals("a page that opened starts fresh", PageFailure.UNREACHABLE, opened.started("https://a.com/b").failed(PageFailure.UNREACHABLE).failure)
    }

    @Test fun `browser errors become reasons people understand`() {
        assertEquals(PageFailure.OFFLINE, pageFailure(-2, online = false))
        assertEquals(PageFailure.UNREACHABLE, pageFailure(-2, online = true))
        assertEquals(PageFailure.UNREACHABLE, pageFailure(-8, online = true))
        assertEquals(PageFailure.UNSAFE, pageFailure(-11, online = true))
        assertEquals(PageFailure.UNSAFE, pageFailure(-16, online = true))
    }
}
