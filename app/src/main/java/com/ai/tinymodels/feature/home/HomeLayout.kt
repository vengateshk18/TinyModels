package com.ai.tinymodels.feature.home

/** Everything on Home, in the order a phone shows it. Each layout shows all of them once. */
internal enum class HomeCard { HERO, IMAGE, CHALLENGE, PAPER, WEEK, GAMES, MODELS, ADVISORY, DEVICE, AD }

private const val COLUMN_DP = 330f
private const val MAX_COLUMNS = 3

/** Columns that fit in [widthDp] without breaking words. Large text needs wider ones. */
internal fun homeColumnCount(widthDp: Float, fontScale: Float): Int =
    (widthDp / (COLUMN_DP * fontScale.coerceAtLeast(1f))).toInt().coerceIn(1, MAX_COLUMNS)

internal fun homeCards(columns: Int): List<List<HomeCard>> = when (columns) {
    1 -> listOf(HomeCard.entries)
    2 -> listOf(
        listOf(HomeCard.HERO, HomeCard.PAPER, HomeCard.WEEK, HomeCard.GAMES, HomeCard.AD),
        listOf(HomeCard.IMAGE, HomeCard.CHALLENGE, HomeCard.MODELS, HomeCard.ADVISORY, HomeCard.DEVICE)
    )
    else -> listOf(
        listOf(HomeCard.HERO, HomeCard.PAPER, HomeCard.GAMES, HomeCard.AD),
        listOf(HomeCard.IMAGE, HomeCard.CHALLENGE, HomeCard.WEEK),
        listOf(HomeCard.MODELS, HomeCard.ADVISORY, HomeCard.DEVICE)
    )
}

/**
 * Whether Tiny is on the left of [card] (the right in right-to-left languages). It changes sides from
 * one card to the next, so several Tinys look like one that moves about and not like a row of copies.
 */
internal fun tinyAtStart(card: HomeCard, columns: Int): Boolean = when (card) {
    HomeCard.IMAGE -> columns == 1
    // Always across from the picture card above it.
    HomeCard.CHALLENGE -> columns > 1
    else -> false
}

/** From this width on the tabs stand beside the content, as on tablets and phones held sideways. */
internal fun usesSideMenu(screenWidthDp: Int): Boolean = screenWidthDp >= 600
