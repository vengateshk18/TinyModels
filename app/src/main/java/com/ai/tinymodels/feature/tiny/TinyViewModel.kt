package com.ai.tinymodels.feature.tiny

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.data.documents.DocumentLibrary
import com.ai.tinymodels.data.imagegen.GeneratedImageRepository
import com.ai.tinymodels.domain.daily.DailyChallengeSource
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.GameRecordSource
import com.ai.tinymodels.domain.games.GameStats
import com.ai.tinymodels.domain.model.TinyLook
import com.ai.tinymodels.domain.repository.ChatRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.ai.tinymodels.domain.tiny.TinyProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What Tiny knows about the time you spent together. It is counted from what the app saves anyway. */
internal data class TinyMemory(val progress: TinyProgress = TinyProgress(), val streak: Int = 0, val solvedToday: Boolean = false)

@HiltViewModel
internal class TinyViewModel @Inject constructor(
    private val settings: SettingsRepository,
    chats: ChatRepository,
    documents: DocumentLibrary,
    images: GeneratedImageRepository,
    games: GameRecordSource,
    challenge: DailyChallengeSource
) : ViewModel() {
    val look = settings.settings.map { it.tiny }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Until when the colours and movements can be changed without an ad. */
    val openUntil = settings.settings.map { it.tinyLookUntil }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    /** Runs when an ad was watched: opens both for a day and makes the change it was watched for. */
    fun unlock(change: (TinyLook) -> TinyLook) {
        viewModelScope.launch {
            settings.unlockTiny()
            settings.setTiny(change(settings.getSettings().tiny))
        }
    }

    /** Null until everything is counted, so nothing is shown as missing for a moment. */
    val memory = combine(
        chats.observeChatSummaries().map { it.size }, documents.documents.map { it.size }, images.observeCount(),
        games.observeRecords(), challenge.progress
    ) { chatCount, documentCount, imageCount, records, solved ->
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val finished = records.filter { it.outcome != GameOutcome.IN_PROGRESS }
        val played = finished.mapTo(mutableSetOf()) { Instant.ofEpochMilli(it.updatedAt).atZone(zone).toLocalDate() }
        TinyMemory(
            TinyProgress(
                chatCount, documentCount, imageCount, solved.solvedDays.size, finished.count { it.outcome == GameOutcome.WIN },
                (played + solved.solvedDays).size
            ),
            GameStats.from(records, today, zone, solved.activeDays).dayStreak,
            solved.solvedOn(today)
        )
    }.map<TinyMemory, TinyMemory?> { it }.catch { emit(TinyMemory()) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun update(change: (TinyLook) -> TinyLook) {
        viewModelScope.launch { settings.setTiny(change(settings.getSettings().tiny)) }
    }
}
