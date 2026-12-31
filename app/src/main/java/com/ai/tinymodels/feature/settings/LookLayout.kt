package com.ai.tinymodels.feature.settings

import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.ai.tinymodels.R

// How the screens that change the app's look (Tiny, theme, chat background) use the space they get.

private const val TWO_PANES_DP = 560f

/** What is being changed stands beside the choices on wide screens, so both stay in view. */
internal fun sideBySide(widthDp: Float, heightDp: Float): Boolean = widthDp >= TWO_PANES_DP && widthDp > heightDp

/** Columns of at least [minimumDp] in [widthDp]. Large text needs wider ones. */
internal fun lookColumns(widthDp: Float, fontScale: Float, minimumDp: Float, most: Int, least: Int = 1): Int =
    (widthDp / (minimumDp * fontScale.coerceAtLeast(1f))).toInt().coerceIn(least, most)

/** What an ad opens, or until when it is open. */
@Composable
internal fun openUntilText(until: Long): String = if (until == 0L) stringResource(R.string.settings_chat_background_special_locked)
else stringResource(R.string.settings_chat_background_special_until, DateUtils.formatDateTime(LocalContext.current, until,
    DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY))
