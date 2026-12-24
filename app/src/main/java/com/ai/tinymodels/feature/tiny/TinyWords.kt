package com.ai.tinymodels.feature.tiny

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.tiny.TinyLine

@Composable
internal fun TinyLine.text(streak: Int): String = when (this) {
    TinyLine.HOT -> stringResource(R.string.tiny_say_hot)
    TinyLine.LOW_BATTERY -> stringResource(R.string.tiny_say_low_battery)
    TinyLine.NO_MODEL -> stringResource(R.string.tiny_say_no_model)
    TinyLine.HOLIDAYS -> stringResource(R.string.tiny_say_holidays)
    TinyLine.NEW_YEAR -> stringResource(R.string.tiny_say_new_year)
    TinyLine.MORNING -> stringResource(R.string.tiny_say_morning)
    TinyLine.AFTERNOON -> stringResource(R.string.tiny_say_afternoon)
    TinyLine.EVENING -> stringResource(R.string.tiny_say_evening)
    TinyLine.NIGHT -> stringResource(R.string.tiny_say_night)
    TinyLine.STREAK -> pluralStringResource(R.plurals.tiny_say_streak, streak, streak)
    TinyLine.CHALLENGE -> stringResource(R.string.tiny_say_challenge)
    TinyLine.SOLVED -> stringResource(R.string.tiny_say_solved)
    TinyLine.DOCUMENT -> stringResource(R.string.tiny_say_document)
    TinyLine.IMAGE -> stringResource(R.string.tiny_say_image)
    TinyLine.VOICE -> stringResource(R.string.tiny_say_voice)
    TinyLine.PRIVATE -> stringResource(R.string.tiny_say_private)
    TinyLine.OFFLINE -> stringResource(R.string.tiny_say_offline)
    TinyLine.JOKE -> stringResource(R.string.tiny_say_joke)
    TinyLine.TICKLE -> stringResource(R.string.tiny_say_tickle)
}
