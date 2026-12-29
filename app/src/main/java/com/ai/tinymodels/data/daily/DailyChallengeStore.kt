package com.ai.tinymodels.data.daily

import com.ai.tinymodels.domain.daily.DailyChessSource
import com.ai.tinymodels.domain.daily.ChessPuzzles
import com.ai.tinymodels.domain.daily.ChessPuzzle
import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ai.tinymodels.domain.daily.ChallengeProgress
import com.ai.tinymodels.domain.daily.DailyChallengeSource
import com.ai.tinymodels.domain.daily.DailyPuzzle
import com.ai.tinymodels.domain.daily.DailyPuzzles
import com.ai.tinymodels.domain.daily.ReminderPace
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val Context.challengeStore by preferencesDataStore(name = "daily_challenge")

@Singleton
class DailyChallengeStore @Inject constructor(@ApplicationContext private val context: Context) : DailyChallengeSource, DailyChessSource {
    private companion object {
        val PROGRESS = stringPreferencesKey("progress")
        val PACE = stringPreferencesKey("pace")
        val CHESS_PROGRESS = stringPreferencesKey("chess_progress")
        const val PUZZLES = "daily/connect_four.txt"
        const val CHESS_PUZZLES = "daily/chess.txt"
    }

    @Volatile private var puzzles: DailyPuzzles? = null
    @Volatile private var chessPuzzles: ChessPuzzles? = null

    override val progress: Flow<ChallengeProgress> =
        context.challengeStore.data.map { ChallengeProgress.decode(it[PROGRESS]) }

    override suspend fun puzzle(date: LocalDate): DailyPuzzle {
        val loaded = puzzles ?: withContext(Dispatchers.IO) {
            DailyPuzzles.parse(context.assets.open(PUZZLES).bufferedReader().use { it.readText() })
        }.also { puzzles = it }
        return loaded.on(date)
    }

    override suspend fun update(change: (ChallengeProgress) -> ChallengeProgress) {
        context.challengeStore.edit { it[PROGRESS] = change(ChallengeProgress.decode(it[PROGRESS])).encode() }
    }

    override val chessProgress: Flow<ChallengeProgress> =
        context.challengeStore.data.map { ChallengeProgress.decode(it[CHESS_PROGRESS]) }

    override suspend fun chessPuzzle(date: LocalDate): ChessPuzzle {
        val loaded = chessPuzzles ?: withContext(Dispatchers.IO) {
            ChessPuzzles.parse(context.assets.open(CHESS_PUZZLES).bufferedReader().use { it.readText() })
        }.also { chessPuzzles = it }
        return loaded.on(date)
    }

    override suspend fun updateChess(change: (ChallengeProgress) -> ChallengeProgress) {
        context.challengeStore.edit { it[CHESS_PROGRESS] = change(ChallengeProgress.decode(it[CHESS_PROGRESS])).encode() }
    }

    suspend fun pace(): ReminderPace = ReminderPace.decode(context.challengeStore.data.first()[PACE])

    suspend fun updatePace(change: (ReminderPace) -> ReminderPace) {
        context.challengeStore.edit { it[PACE] = change(ReminderPace.decode(it[PACE])).encode() }
    }

    suspend fun clear() {
        context.challengeStore.edit { it.clear() }
    }
}
