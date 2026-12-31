package com.ai.tinymodels.data.worker

import androidx.work.workDataOf
import com.ai.tinymodels.feature.daily.DailyPictures
import com.ai.tinymodels.domain.games.DailyWord
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.GameRecord
import com.ai.tinymodels.domain.daily.ChallengeProgress
import com.ai.tinymodels.domain.daily.DailyGame
import com.ai.tinymodels.core.common.DailyGameNotifier
import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ai.tinymodels.data.daily.DailyChallengeStore
import com.ai.tinymodels.data.daily.DailyWork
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

/** Reminds about one of the daily games, and only when it has not been played today. */
@HiltWorker
internal class DailyChallengeWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val settings: SettingsRepository,
    private val challenge: DailyChallengeStore,
    private val games: GameRecordSource
) : CoroutineWorker(appContext, workerParams) {
    private val game = DailyGame.from(inputData.getString(GAME))

    override suspend fun doWork(): Result {
        try {
            remind()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A missed reminder is not worth a retry later in the night.
        }
        if (settings.getSettings().challengeReminderEnabled) work.getValue(game).schedule(applicationContext, game.time)
        return Result.success()
    }

    private suspend fun remind() {
        val preferences = settings.getSettings()
        val today = LocalDate.now()
        if (!preferences.challengeReminderEnabled || !DailyGameNotifier.channel.canPost(applicationContext) || challenge.reminded(game, today)) return
        val records = games.observeRecords().first()
        val progress = challenge.progress.first()
        if (dailyGamePlayed(game, today, progress, challenge.chessProgress.first(), records)) return
        var moves = 0
        val picture = when (game) {
            DailyGame.CONNECT_FOUR -> challenge.puzzle(today).let { moves = it.winIn; DailyPictures.connectFour(preferences, it.board()) }
            DailyGame.CHESS -> challenge.chessPuzzle(today).let { moves = it.mateIn; DailyPictures.chess(preferences, it.game().position) }
            DailyGame.WORD -> DailyPictures.word(preferences)
        }
        val streak = GameStats.from(records, today, ZoneId.systemDefault(), progress.activeDays).dayStreak
        if (DailyGameNotifier.post(applicationContext, game, moves, streak, picture, WidgetNavigation.openDaily(applicationContext, game)))
            challenge.markReminded(game, today)
    }

    companion object {
        private const val GAME = "game"
        val work: Map<DailyGame, DailyWork> = DailyGame.entries.associateWith {
            DailyWork("daily_reminder_${it.key}", DailyChallengeWorker::class.java, input = workDataOf(GAME to it.key))
        }

        /** Test builds of the next version had one evening reminder under this name. */
        const val OLD_WORK = "daily_challenge_reminder"
    }
}

/** A finished word counts even when it was not guessed: there is only one a day. */
internal fun dailyGamePlayed(
    game: DailyGame, today: LocalDate, connectFour: ChallengeProgress, chess: ChallengeProgress, records: List<GameRecord>
): Boolean = when (game) {
    DailyGame.CONNECT_FOUR -> connectFour.solvedOn(today)
    DailyGame.CHESS -> chess.solvedOn(today)
    DailyGame.WORD -> records.any { it.id == DailyWord.id(today) && it.outcome != GameOutcome.IN_PROGRESS }
}
