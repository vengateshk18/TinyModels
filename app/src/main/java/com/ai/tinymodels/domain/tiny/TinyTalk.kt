package com.ai.tinymodels.domain.tiny

import com.ai.tinymodels.core.ui.tiny.TinyMood
import java.time.LocalDate

/** Where touching Tiny's speech bubble leads. */
enum class TinyAction { MODELS, CHALLENGE, DOCUMENT, IMAGE, VOICE }

/**
 * Everything Tiny says on Home. Friendly and useful, never needy: no "I missed you", no lost streaks,
 * nothing that makes anybody feel bad for not opening an app.
 */
enum class TinyLine(val mood: TinyMood, val action: TinyAction? = null) {
    HOT(TinyMood.SLEEPY), LOW_BATTERY(TinyMood.SLEEPY), NO_MODEL(TinyMood.CURIOUS, TinyAction.MODELS),
    HOLIDAYS(TinyMood.HAPPY), NEW_YEAR(TinyMood.CHEER),
    MORNING(TinyMood.HAPPY), AFTERNOON(TinyMood.IDLE), EVENING(TinyMood.IDLE), NIGHT(TinyMood.SLEEPY),
    STREAK(TinyMood.HAPPY), CHALLENGE(TinyMood.CURIOUS, TinyAction.CHALLENGE), SOLVED(TinyMood.CHEER),
    DOCUMENT(TinyMood.READING, TinyAction.DOCUMENT), IMAGE(TinyMood.PAINTING, TinyAction.IMAGE), VOICE(TinyMood.LISTENING, TinyAction.VOICE),
    PRIVATE(TinyMood.IDLE), OFFLINE(TinyMood.HAPPY), JOKE(TinyMood.CONFUSED), TICKLE(TinyMood.LOVE)
}

/** What Tiny knows when it greets somebody. Everything comes from the phone itself. */
data class TinyDay(
    val hour: Int,
    val date: LocalDate,
    val hasModel: Boolean,
    val hot: Boolean = false,
    val batteryLow: Boolean = false,
    val streak: Int = 0,
    val challengeSolved: Boolean = false,
    val documents: Int = 0,
    val images: Int = 0,
    val canPaint: Boolean = true
)

private const val STREAK_WORTH_SAYING = 3

/** What there is to say now, the most fitting first. The rest is mixed differently every day. */
fun tinyLines(day: TinyDay): List<TinyLine> {
    val first = buildList {
        if (day.hot) add(TinyLine.HOT)
        if (day.batteryLow) add(TinyLine.LOW_BATTERY)
        if (!day.hasModel) add(TinyLine.NO_MODEL)
        when {
            day.date.monthValue == 12 && day.date.dayOfMonth in 24..26 -> add(TinyLine.HOLIDAYS)
            day.date.dayOfYear == 1 -> add(TinyLine.NEW_YEAR)
            else -> add(
                when (day.hour) {
                    in 5..11 -> TinyLine.MORNING
                    in 12..16 -> TinyLine.AFTERNOON
                    in 17..21 -> TinyLine.EVENING
                    else -> TinyLine.NIGHT
                }
            )
        }
    }
    val rest = buildList {
        if (day.streak >= STREAK_WORTH_SAYING) add(TinyLine.STREAK)
        add(if (day.challengeSolved) TinyLine.SOLVED else TinyLine.CHALLENGE)
        if (day.hasModel) {
            if (day.documents == 0) add(TinyLine.DOCUMENT)
            if (day.images == 0 && day.canPaint) add(TinyLine.IMAGE)
            add(TinyLine.VOICE)
        }
        add(TinyLine.PRIVATE)
        add(TinyLine.OFFLINE)
        add(TinyLine.JOKE)
    }
    val turn = Math.floorMod(day.date.toEpochDay(), rest.size)
    return first + rest.drop(turn) + rest.take(turn)
}
