package com.ai.tinymodels.feature.chat.voice

/** Available body space excludes the toolbar, system bars and display cutout. */
internal class VoiceBodyLayout(widthDp: Int, heightDp: Int, fontScale: Float) {
    // A folded device or a split-screen app can be narrow even in landscape.
    val split = widthDp >= 480 && widthDp >= heightDp * 1.12f
    val compact = heightDp < 400 || fontScale > 1.25f

    // In a stacked layout the artwork yields to the controls and captions first.
    // A tiny decorative orb is less useful than an extra line of transcript.
    val orbDp = if (split) {
        minOf(280f, widthDp * .36f, heightDp * .86f)
    } else {
        val spare = heightDp - 80f - 120f * fontScale.coerceAtLeast(1f)
        minOf(250f, widthDp * .78f, heightDp * .46f, spare * .84f)
    }.toInt().takeIf { it >= 72 } ?: 0
}

internal fun voiceBarGap(width: Float, bars: Int, preferred: Float): Float =
    minOf(preferred, width / (2 * bars.coerceAtLeast(1)))
