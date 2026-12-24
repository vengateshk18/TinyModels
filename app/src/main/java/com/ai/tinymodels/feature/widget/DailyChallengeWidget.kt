package com.ai.tinymodels.feature.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.daily.DailyChallengeSource
import com.ai.tinymodels.domain.games.GameRecordSource
import com.ai.tinymodels.domain.games.GameStats
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface DailyChallengeEntryPoint {
    fun challenge(): DailyChallengeSource
    fun games(): GameRecordSource
}

/** Today's puzzle and the current streak; one tap opens it. */
class DailyChallengeWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = EntryPointAccessors.fromApplication(context.applicationContext, DailyChallengeEntryPoint::class.java)
        val today = LocalDate.now()
        val progress = entryPoint.challenge().progress.first()
        val winIn = entryPoint.challenge().puzzle(today).winIn
        val records = entryPoint.games().observeRecords().first()
        val streak = GameStats.from(records, today, ZoneId.systemDefault(), progress.activeDays).dayStreak
        provideContent { GlanceTheme { Content(context, winIn, streak, progress.solvedOn(today)) } }
    }

    @Composable
    private fun Content(context: Context, winIn: Int, streak: Int, solved: Boolean) {
        val colors = GlanceTheme.colors
        val resources = context.resources
        WidgetCard(currentWidgetLayout(), actionStartActivity(WidgetNavigation.openChallenge(context)), cornerRadius = 22) {
            Box(GlanceModifier.size(44.dp).cornerRadius(14.dp).background(if (solved) colors.primary else colors.primaryContainer),
                contentAlignment = Alignment.Center) {
                Text(if (solved) "✓" else winIn.toString(), style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp,
                    color = if (solved) colors.onPrimary else colors.onPrimaryContainer))
            }
            Spacer(GlanceModifier.width(12.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(context.getString(R.string.daily_challenge_title), maxLines = 1,
                    style = TextStyle(color = colors.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp))
                Spacer(GlanceModifier.height(2.dp))
                Text(if (solved) context.getString(R.string.daily_card_done) else resources.getQuantityString(R.plurals.daily_goal, winIn, winIn),
                    modifier = GlanceModifier.fillMaxWidth(), maxLines = 2,
                    style = TextStyle(color = colors.onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp))
                if (streak > 0) Text("🔥 " + resources.getQuantityString(R.plurals.games_streak_days, streak, streak), maxLines = 1,
                    style = TextStyle(color = colors.onSurfaceVariant, fontSize = 12.sp))
            }
        }
    }

    companion object {
        fun requestUpdate(context: Context) {
            CoroutineScope(Dispatchers.Default).launch {
                runCatching { DailyChallengeWidget().updateAll(context.applicationContext) }
            }
        }
    }
}

class DailyChallengeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DailyChallengeWidget()
}
