package com.ai.tinymodels.feature.chat.model

/** A single frame of the animated thinking icon. */
data class ThinkingAnimationFrame(
    val scale: Float,
    val alpha: Float
)

/** Pure animation math for the animated thinking icon. */
object ThinkingAnimationPolicy {

    private const val REST_SCALE = 0.88f
    private const val EXPANDED_SCALE = 1.12f
    private const val REST_ALPHA = 0.55f
    private const val FULL_ALPHA = 1.0f

    fun frame(progress: Float): ThinkingAnimationFrame {
        val fraction = progress.coerceIn(0f, 1f)
        return ThinkingAnimationFrame(
            scale = lerp(REST_SCALE, EXPANDED_SCALE, fraction),
            alpha = lerp(REST_ALPHA, FULL_ALPHA, fraction)
        )
    }

    private fun lerp(start: Float, stop: Float, fraction: Float): Float =
        start + (stop - start) * fraction
}
