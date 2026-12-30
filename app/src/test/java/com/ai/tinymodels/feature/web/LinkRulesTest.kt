package com.ai.tinymodels.feature.web

import org.junit.Assert.assertEquals
import org.junit.Test

class LinkRulesTest {
    @Test fun `web pages open in the app and always over https`() {
        assertEquals(LinkTarget.Page("https://github.com/a?b=c|d"), linkTarget(" https://github.com/a?b=c|d "))
        assertEquals(LinkTarget.Page("https://example.com/x"), linkTarget("http://example.com/x"))
        assertEquals(LinkTarget.Page("https://example.com"), linkTarget("HTTPS://example.com"))
        assertEquals(LinkTarget.Page("https://www.nasa.gov/moon"), linkTarget("www.nasa.gov/moon"))
    }

    @Test fun `mail phone and store links go to their own app`() {
        for (it in listOf("mailto:a@b.com", "tel:+123", "market://details?id=x")) assertEquals(LinkTarget.App(it), linkTarget(it))
    }

    @Test fun `anything that could run code or hide where it goes is blocked`() {
        for (it in listOf("javascript:alert(1)", "file:///data/x", "content://x/y", "intent://x#Intent;end", "data:text/html,x",
            "https://google.com@evil.com/", "https://google.com\\@evil.com", "https://", "https:///x", "hello", "", "https://a b.com"))
            assertEquals(it, LinkTarget.Blocked, linkTarget(it))
    }

    @Test fun `the site name is short`() {
        assertEquals("huggingface.co", linkHost("https://huggingface.co/papers/1"))
        assertEquals("nasa.gov", linkHost("https://www.nasa.gov:443?x"))
    }
}
