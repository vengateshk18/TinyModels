package com.ai.tinymodels.domain.tiny

import com.ai.tinymodels.domain.model.TinyOutfit
import java.time.LocalDate

/** Counted on the phone from what is already saved there. */
data class TinyProgress(
    val chats: Int = 0,
    val documents: Int = 0,
    val images: Int = 0,
    val challenges: Int = 0,
    val gamesWon: Int = 0,
    /** Days with a finished game or puzzle, counted in total: a missed day costs nothing. */
    val activeDays: Int = 0
)

/** What Tiny can wear. Trying the app's features is the only way to earn something; nothing is for sale. */
object TinyWardrobe {
    private class Goal(val wanted: Int, val reached: (TinyProgress) -> Int)

    private val goals = mapOf(
        TinyOutfit.GLASSES to Goal(1, TinyProgress::documents),
        TinyOutfit.ARTIST to Goal(1, TinyProgress::images),
        TinyOutfit.PARTY to Goal(1, TinyProgress::challenges),
        TinyOutfit.BOW to Goal(3, TinyProgress::gamesWon),
        TinyOutfit.BEANIE to Goal(5, TinyProgress::chats),
        TinyOutfit.HEADPHONES to Goal(15, TinyProgress::chats),
        TinyOutfit.CROWN to Goal(7, TinyProgress::activeDays)
    )

    fun unlocked(progress: TinyProgress, date: LocalDate): Set<TinyOutfit> = TinyOutfit.entries.filter { outfit ->
        if (outfit == TinyOutfit.SANTA) inSeason(date) else progress(outfit, progress)?.let { (have, want) -> have >= want } ?: true
    }.toSet()

    /** How much is done and how much is needed; null when there is nothing to do for it. */
    fun progress(outfit: TinyOutfit, progress: TinyProgress): Pair<Int, Int>? =
        goals[outfit]?.let { it.reached(progress).coerceIn(0, it.wanted) to it.wanted }

    private fun inSeason(date: LocalDate) = date.monthValue == 12 || (date.monthValue == 1 && date.dayOfMonth <= 6)
}
