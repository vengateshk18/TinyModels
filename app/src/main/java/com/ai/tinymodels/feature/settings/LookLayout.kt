package com.ai.tinymodels.feature.settings

// How the screens that change the app's look (Tiny, theme, chat background) use the space they get.

private const val TWO_PANES_DP = 560f

/** What is being changed stands beside the choices on wide screens, so both stay in view. */
internal fun sideBySide(widthDp: Float, heightDp: Float): Boolean = widthDp >= TWO_PANES_DP && widthDp > heightDp

/** Columns of at least [minimumDp] in [widthDp]. Large text needs wider ones. */
internal fun lookColumns(widthDp: Float, fontScale: Float, minimumDp: Float, most: Int, least: Int = 1): Int =
    (widthDp / (minimumDp * fontScale.coerceAtLeast(1f))).toInt().coerceIn(least, most)
