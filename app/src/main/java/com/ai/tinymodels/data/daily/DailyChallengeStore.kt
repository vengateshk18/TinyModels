package com.ai.tinymodels.data.daily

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
class DailyChallengeStore @Inject constructor(@ApplicationContext private val context: Context) : DailyChallengeSource {
    private companion object {
        val PROGRESS = stringPreferencesKey("progress")
        val PACE = stringPreferencesKey("pace")
        const val PUZZLES = "daily/connect_four.txt"
    }

    @Volatile private var puzzles: DailyPuzzles? = null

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

    suspend fun pace(): ReminderPace = ReminderPace.decode(context.challengeStore.data.first()[PACE])

    suspend fun updatePace(change: (ReminderPace) -> ReminderPace) {
        context.challengeStore.edit { it[PACE] = change(ReminderPace.decode(it[PACE])).encode() }
    }

    suspend fun clear() {
        context.challengeStore.edit { it.clear() }
    }
}
