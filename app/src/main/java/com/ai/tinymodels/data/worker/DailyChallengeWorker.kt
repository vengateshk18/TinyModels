package com.ai.tinymodels.data.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ai.tinymodels.core.common.DailyChallengeNotifier
import com.ai.tinymodels.data.daily.DailyChallengeStore
import com.ai.tinymodels.data.daily.DailyWork
import com.ai.tinymodels.domain.daily.DailySchedule
import com.ai.tinymodels.domain.games.GameRecordSource
import com.ai.tinymodels.domain.games.GameStats
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.ai.tinymodels.feature.widget.WidgetNavigation
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/** Reminds about today's challenge in the evening, and only when it is still unsolved. */
@HiltWorker
internal class DailyChallengeWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val settings: SettingsRepository,
    private val challenge: DailyChallengeStore,
    private val games: GameRecordSource
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        try {
            remind()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A missed reminder is not worth a retry later in the night.
        }
        if (settings.getSettings().challengeReminderEnabled) work.schedule(applicationContext, DailySchedule.CHALLENGE_TIME)
        return Result.success()
    }

    private suspend fun remind() {
        if (!settings.getSettings().challengeReminderEnabled) return
        val today = LocalDate.now()
        val progress = challenge.progress.first()
        if (progress.solvedOn(today) || !challenge.pace().allows(today)) return
        val streak = GameStats.from(games.observeRecords().first(), today, ZoneId.systemDefault(), progress.activeDays).dayStreak
        val posted = DailyChallengeNotifier.post(
            applicationContext, challenge.puzzle(today).winIn, streak, WidgetNavigation.openChallenge(applicationContext)
        )
        if (posted) challenge.updatePace { it.sent(today) }
    }

    companion object {
        val work = DailyWork("daily_challenge_reminder", DailyChallengeWorker::class.java)
    }
}
