package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.R
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The "+" menu in the chat input bar holds the photo-attach entry and the
 * web-search toggle. These pin the menu's contents and the switch state so
 * the UI cannot silently drop an entry or misreport the toggle.
 */
class ChatOptionsMenuTest {

    @Test fun `menu holds take-photo, attach-photo, web-search then tools when all usable`() {
        val items = buildPlusMenuItems(
            webSearchAvailable = true,
            webSearchEnabled = false,
            canAttachPhoto = true,
            supportsVision = true
        )
        assertEquals(
            listOf(
                PlusMenuItem.TakePhoto(enabled = true, disabledReasonRes = null),
                PlusMenuItem.AttachPhoto(enabled = true, disabledReasonRes = null),
                PlusMenuItem.WebSearch(checked = false, enabled = true),
                PlusMenuItem.Tools(activeCount = 0)
            ),
            items
        )
    }

    @Test fun `tools entry counts the tools and skills this chat sends`() {
        val items = buildPlusMenuItems(
            webSearchAvailable = true,
            webSearchEnabled = false,
            canAttachPhoto = true,
            supportsVision = true,
            activeTools = 3
        )
        assertEquals(PlusMenuItem.Tools(activeCount = 3), items.last())
    }

    @Test fun `web-search switch reflects the opt-in state`() {
        val items = buildPlusMenuItems(
            webSearchAvailable = true,
            webSearchEnabled = true,
            canAttachPhoto = true,
            supportsVision = true
        )
        assertEquals(PlusMenuItem.WebSearch(checked = true, enabled = true), items[2])
    }

    @Test fun `web-search switch is off and disabled when globally unavailable`() {
        val items = buildPlusMenuItems(
            webSearchAvailable = false,
            webSearchEnabled = true,
            canAttachPhoto = true,
            supportsVision = true
        )
        // The tool cannot run while the global gate is off, so the switch
        // must not claim it is on.
        assertEquals(PlusMenuItem.WebSearch(checked = false, enabled = false), items[2])
    }

    @Test fun `photo actions are disabled while they cannot be used`() {
        val items = buildPlusMenuItems(
            webSearchAvailable = true,
            webSearchEnabled = false,
            canAttachPhoto = false,
            supportsVision = true
        )
        assertEquals(PlusMenuItem.TakePhoto(enabled = false, disabledReasonRes = null), items[0])
        assertEquals(PlusMenuItem.AttachPhoto(enabled = false, disabledReasonRes = null), items[1])
    }

    @Test fun `text-only model disables photo entries with a reason`() {
        val items = buildPlusMenuItems(
            webSearchAvailable = true,
            webSearchEnabled = false,
            canAttachPhoto = true,
            supportsVision = false
        )
        val take = items[0] as PlusMenuItem.TakePhoto
        val pick = items[1] as PlusMenuItem.AttachPhoto
        assertEquals(false, take.enabled)
        assertEquals(R.string.chat_attach_photo_unavailable, take.disabledReasonRes)
        assertEquals(false, pick.enabled)
        assertEquals(R.string.chat_attach_photo_unavailable, pick.disabledReasonRes)
        assertEquals(PlusMenuItem.WebSearch(checked = false, enabled = true), items[2])
    }

    @Test fun `text-only menu keeps the web-search switch state`() {
        val items = buildPlusMenuItems(
            webSearchAvailable = true,
            webSearchEnabled = true,
            canAttachPhoto = true,
            supportsVision = false
        )
        val take = items[0] as PlusMenuItem.TakePhoto
        val pick = items[1] as PlusMenuItem.AttachPhoto
        assertEquals(false, take.enabled)
        assertEquals(false, pick.enabled)
        assertEquals(PlusMenuItem.WebSearch(checked = true, enabled = true), items[2])
    }

    private fun full(
        documents: Int = 0, photo: Boolean = false, web: Boolean = false, tools: Int = 0, language: String = ""
    ) = buildPlusMenuItems(
        webSearchAvailable = true, webSearchEnabled = web, canAttachPhoto = true, supportsVision = true, activeTools = tools,
        documentCount = documents, photoAttached = photo, replyLanguage = language, ownBackground = true, canCreateImage = true
    )

    @Test fun `create image is the last entry`() {
        assertEquals(PlusMenuItem.CreateImage, full().last())
        assertEquals(
            listOf("TakePhoto", "AttachPhoto", "Documents", "WebSearch", "Tools", "ReplyLanguage", "AppBackground", "CreateImage"),
            full().map { it::class.simpleName }
        )
    }

    @Test fun `the plus button has a dot for anything that is switched on or attached`() {
        assertEquals(false, full().any { it.active })
        assertEquals(listOf(PlusMenuItem.Documents(2)), full(documents = 2).filter { it.active })
        assertEquals(1, full(photo = true).count { it.active })
        assertEquals(1, full(web = true).count { it.active })
        assertEquals(1, full(tools = 1).count { it.active })
        assertEquals(listOf(PlusMenuItem.ReplyLanguage("de")), full(language = "de").filter { it.active })
    }

    @Test fun `web search that cannot run has no dot`() {
        val items = buildPlusMenuItems(webSearchAvailable = false, webSearchEnabled = true, canAttachPhoto = true, supportsVision = true)
        assertEquals(false, items.any { it.active })
    }
}
