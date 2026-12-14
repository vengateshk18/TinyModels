package com.ai.tinymodels.feature.settings

import kotlin.math.roundToInt

/** Integer stops avoid float drift. Dragging edits a local draft; only finish submits a change. */
@ConsistentCopyVisibility
internal data class FontSizeDraft private constructor(val percent: Int, private val submitted: Int) {
    val scale: Float get() = percent / 100f

    fun preview(requested: Float) = copy(percent = snap(requested))
    fun smaller() = preview((percent - STEP).toFloat())
    fun larger() = preview((percent + STEP).toFloat())
    fun reset() = copy(percent = DEFAULT)

    fun finish(save: (Float) -> Unit): FontSizeDraft {
        if (percent == submitted) return this
        save(scale)
        return copy(submitted = percent)
    }

    companion object {
        const val MIN = 85
        const val MAX = 130
        const val DEFAULT = 100
        private const val STEP = 5
        const val INNER_STOPS = (MAX - MIN) / STEP - 1

        fun fromScale(scale: Float): FontSizeDraft {
            val percent = snap(scale * 100f)
            return FontSizeDraft(percent, percent)
        }

        private fun snap(percent: Float): Int = if (percent.isFinite()) {
            (percent.coerceIn(MIN.toFloat(), MAX.toFloat()) / STEP).roundToInt() * STEP
        } else DEFAULT
    }
}
