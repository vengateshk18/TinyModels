package com.ai.tinymodels.feature.widget

import com.ai.tinymodels.feature.discover.PdfReadingPosition
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetStateResolverTest {

    @Test
    fun `no downloaded models shows get started state`() {
        val state = WidgetStateResolver.resolve(
            downloadedModelCount = 0,
            lastChatTitle = null
        )

        assertEquals(WidgetDisplayState.GET_STARTED, state.displayState)
    }

    @Test
    fun `downloaded models with no chats shows ready state`() {
        val state = WidgetStateResolver.resolve(
            downloadedModelCount = 2,
            lastChatTitle = null
        )

        assertEquals(WidgetDisplayState.READY, state.displayState)
        assertEquals(2, state.downloadedModelCount)
    }

    @Test
    fun `downloaded models with chat shows continue state`() {
        val state = WidgetStateResolver.resolve(
            downloadedModelCount = 1,
            lastChatTitle = "Trip planning"
        )

        assertEquals(WidgetDisplayState.CONTINUE, state.displayState)
        assertEquals("Trip planning", state.lastChatTitle)
    }

    @Test
    fun `widget keeps a meaningful chat title without leading or trailing whitespace`() {
        val state = WidgetStateResolver.resolve(2, "  Trip planning  ", "chat-id")

        assertEquals(WidgetDisplayState.CONTINUE, state.displayState)
        assertEquals("Trip planning", state.lastChatTitle)
        assertEquals("chat-id", state.lastChatId)
    }
}

class WidgetLayoutTest {
    @Test
    fun `quick chat shows its action label only when wide`() {
        assertEquals(false, WidgetLayout(180f, 60f).quickActionLabel)
        assertEquals(true, WidgetLayout(330f, 180f).quickActionLabel)
    }

    @Test
    fun `paper widget at the Home card size uses the Home card cover, gap and title`() {
        val home = WidgetLayout(330f, 116f)

        assertEquals(12, home.padding)
        assertEquals(92, home.paperCoverSize)
        assertEquals(14, home.paperGap)
        assertEquals(2, home.paperTitleLines)
        assertEquals(true, home.paperBadge)
    }

    @Test
    fun `paper cover grows with the space but stays a third of the width so the text keeps room`() {
        assertEquals(72, WidgetLayout(250f, 96f).paperCoverSize)
        assertEquals(118, WidgetLayout(330f, 220f).paperCoverSize)
        assertEquals(128, WidgetLayout(420f, 300f).paperCoverSize)
    }

    @Test
    fun `summary takes every line left between the title and the action row`() {
        val tall = WidgetLayout(380f, 228f)

        assertEquals(6, tall.paperSummaryLines(titleLines = 3, showProgress = false))
        assertEquals(5, tall.paperSummaryLines(titleLines = 3, showProgress = true))
        assertEquals(8, tall.paperSummaryLines(titleLines = 1, showProgress = false))
        assertEquals(2, WidgetLayout(330f, 170f).paperSummaryLines(titleLines = 3, showProgress = false))
    }

    @Test
    fun `summary is dropped when only the title and action fit, as at the Home card size`() {
        assertEquals(0, WidgetLayout(330f, 116f).paperSummaryLines(titleLines = 2, showProgress = false))
        assertEquals(0, WidgetLayout(250f, 70f).paperSummaryLines(titleLines = 1, showProgress = true))
    }

    @Test
    fun `title lines are estimated from the text width and capped at what the height allows`() {
        val tall = WidgetLayout(380f, 228f)

        assertEquals(1, tall.paperTitleLinesFor("Short title"))
        assertEquals(2, tall.paperTitleLinesFor("A".repeat(40)))
        assertEquals(3, tall.paperTitleLinesFor("Understanding and Harnessing Latent Knowledge in Large Foundation Models"))
        assertEquals(3, tall.paperTitleLinesFor("A".repeat(400)))
        assertEquals(1, WidgetLayout(250f, 70f).paperTitleLinesFor("A".repeat(400)))
    }

    @Test
    fun `cover is exactly as tall as the card content so it lines up with the text`() {
        assertEquals(92, WidgetLayout(330f, 116f).paperCoverHeight)
        assertEquals(204, WidgetLayout(380f, 228f).paperCoverHeight)
    }

    @Test
    fun `cover crop takes the centre of a landscape image at the box proportions`() {
        assertEquals(CoverCrop(308, 0, 384, 600), coverCrop(1000, 600, 128, 200))
    }

    @Test
    fun `cover crop takes the centre band of a portrait image`() {
        assertEquals(CoverCrop(0, 300, 400, 400), coverCrop(400, 1000, 92, 92))
    }

    @Test
    fun `cover crop keeps the whole image when the proportions already match or the box is unknown`() {
        assertEquals(CoverCrop(0, 0, 500, 300), coverCrop(500, 300, 100, 60))
        assertEquals(CoverCrop(0, 0, 500, 300), coverCrop(500, 300, 0, 60))
    }

    @Test
    fun `short paper widget keeps one title line and a small cover without the badge`() {
        val short = WidgetLayout(250f, 70f)

        assertEquals(52, short.paperCoverSize)
        assertEquals(10, short.paperGap)
        assertEquals(1, short.paperTitleLines)
        assertEquals(false, short.paperBadge)
    }

    @Test
    fun `narrow paper widget drops the cover to keep the title readable`() {
        assertEquals(0, WidgetLayout(180f, 116f).paperCoverSize)
        assertEquals(false, WidgetLayout(180f, 116f).paperBadge)
    }

    @Test
    fun `reading cue matches the Home card progress and continue label`() {
        assertEquals(PaperReadingCue(percent = null, continueReading = false), paperReadingCue(null))
        assertEquals(PaperReadingCue(percent = 50, continueReading = true), paperReadingCue(PdfReadingPosition(4, 10)))
        assertEquals(PaperReadingCue(percent = 100, continueReading = false), paperReadingCue(PdfReadingPosition(9, 10)))
    }

    @Test
    fun `paper status distinguishes cached editions from empty and offline results`() {
        val today = "2026-12-11"
        assertEquals(PaperWidgetState.TODAY, paperWidgetState(true, "${today}T00:00:00.000Z", today, true))
        assertEquals(PaperWidgetState.RECENT, paperWidgetState(true, "2026-12-10T00:00:00Z", today, false))
        assertEquals(PaperWidgetState.RECENT, paperWidgetState(true, "", today, true))
        assertEquals(PaperWidgetState.EMPTY, paperWidgetState(false, "", today, true))
        assertEquals(PaperWidgetState.OFFLINE, paperWidgetState(false, "", today, false))
    }
}
