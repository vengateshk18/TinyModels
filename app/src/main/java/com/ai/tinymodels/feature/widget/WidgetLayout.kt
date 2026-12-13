package com.ai.tinymodels.feature.widget

import com.ai.tinymodels.feature.discover.PdfReadingPosition

/** Uses the space reported by the launcher after its own cell padding. */
internal data class WidgetLayout(val widthDp: Float, val heightDp: Float) {
    val short get() = heightDp < 76f
    val narrow get() = widthDp < 218f
    val padding get() = if (short || narrow) 9 else 12
    val quickActionLabel get() = widthDp >= 310f

    /**
     * Width of the cover on the start side. The cover is as tall as the widget, so at the Home card's size it is the
     * Home card's square, and in taller widgets it becomes a portrait page. It never takes more than a third of the
     * width so the title keeps room, and never more than [MAX_COVER].
     */
    val paperCoverSize get() = if (narrow) 0 else minOf(heightDp - 2 * padding, widthDp * COVER_WIDTH_SHARE)
        .toInt().coerceIn(MIN_COVER, MAX_COVER)
    /** The cover is as tall as the card content, so it lines up exactly with the text beside it. */
    val paperCoverHeight get() = (heightDp - 2 * padding).toInt()
    val paperGap get() = if (paperCoverSize >= 72) 14 else 10

    /** Taller widgets get more title and a summary so the card is filled rather than floating in empty space. */
    val paperTitleLines get() = when {
        heightDp < 90f -> 1
        heightDp < 150f -> 2
        else -> 3
    }

    /**
     * Glance cannot measure text, so this budgets the card's height instead: whatever is left after the heading, the
     * title, the optional progress row and the action row is given to the summary, one [SUMMARY_LINE] at a time.
     */
    fun paperSummaryLines(titleLines: Int, showProgress: Boolean): Int {
        val fixed = HEADING + titleLines * TITLE_LINE + GAP + GAP + ACTION + if (showProgress) GAP + PROGRESS else 0
        return ((paperCoverHeight - fixed) / SUMMARY_LINE).coerceAtLeast(0)
    }

    /** Rough count of title lines from its length and the width beside the cover, never above [paperTitleLines]. */
    fun paperTitleLinesFor(title: String): Int {
        val cover = paperCoverSize
        val textWidth = widthDp - 2 * padding - if (cover > 0) cover + paperGap else 0
        val perLine = (textWidth / TITLE_CHAR_WIDTH).toInt().coerceAtLeast(1)
        return ((title.length + perLine - 1) / perLine).coerceIn(1, paperTitleLines)
    }

    /** The upvote pill on the cover, only when the cover is big enough to carry it. */
    val paperBadge get() = paperCoverSize >= 60

    private companion object {
        const val MAX_COVER = 128
        const val MIN_COVER = 40
        const val COVER_WIDTH_SHARE = .36f

        // Heights in dp of the pieces stacked in the paper card's text column; deliberately a little generous.
        const val HEADING = 20
        const val TITLE_LINE = 19
        const val SUMMARY_LINE = 16
        const val PROGRESS = 14
        const val ACTION = 20
        const val GAP = 4
        const val TITLE_CHAR_WIDTH = 7.5f
    }
}

internal enum class PaperWidgetState { TODAY, RECENT, EMPTY, OFFLINE }

internal fun paperWidgetState(available: Boolean, submittedAt: String, today: String, online: Boolean): PaperWidgetState =
    when {
        !available && !online -> PaperWidgetState.OFFLINE
        !available -> PaperWidgetState.EMPTY
        submittedAt.substringBefore('T') == today -> PaperWidgetState.TODAY
        else -> PaperWidgetState.RECENT
    }

/** Reading progress shown under the title; [percent] is null until the paper has been opened. */
internal data class PaperReadingCue(val percent: Int?, val continueReading: Boolean)

internal fun paperReadingCue(position: PdfReadingPosition?): PaperReadingCue {
    if (position == null || !position.started) return PaperReadingCue(null, false)
    return PaperReadingCue((position.progress * 100).toInt(), !position.finished)
}

/** The part of an image kept when it is cropped to a cover; see [coverCrop]. */
internal data class CoverCrop(val x: Int, val y: Int, val width: Int, val height: Int)

/** The largest centred part of the image that has the box's proportions, so scaling it to the box never stretches it. */
internal fun coverCrop(sourceWidth: Int, sourceHeight: Int, boxWidth: Int, boxHeight: Int): CoverCrop {
    if (boxWidth <= 0 || boxHeight <= 0 || sourceWidth <= 0 || sourceHeight <= 0) {
        return CoverCrop(0, 0, sourceWidth, sourceHeight)
    }
    // Compare aspect ratios without division: source wider than the box means trim the sides.
    return if (sourceWidth.toLong() * boxHeight > sourceHeight.toLong() * boxWidth) {
        val width = (sourceHeight.toLong() * boxWidth / boxHeight).toInt()
        CoverCrop((sourceWidth - width) / 2, 0, width, sourceHeight)
    } else {
        val height = (sourceWidth.toLong() * boxHeight / boxWidth).toInt()
        CoverCrop(0, (sourceHeight - height) / 2, sourceWidth, height)
    }
}
