package com.ai.tinymodels.feature.widget

import android.appwidget.AppWidgetProvider
import androidx.annotation.StringRes
import com.ai.tinymodels.R

internal enum class HomeScreenWidget(
    @StringRes val label: Int,
    @StringRes val description: Int,
    val receiver: Class<out AppWidgetProvider>
) {
    QUICK_CHAT(R.string.widget_quick_chat_label, R.string.widget_description, TinyModelsWidgetReceiver::class.java),
    TODAY_PAPER(R.string.today_paper_widget_label, R.string.today_paper_widget_description, TodayPaperWidgetReceiver::class.java),
    DAILY_CHALLENGE(R.string.daily_challenge_title, R.string.daily_widget_description, DailyChallengeWidgetReceiver::class.java)
}
