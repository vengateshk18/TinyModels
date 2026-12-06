package com.ai.tinymodels.feature.home.model

import androidx.compose.runtime.Immutable
import androidx.annotation.StringRes
import com.ai.tinymodels.domain.model.DownloadedModel
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.feature.home.DeviceInfoState
import com.ai.tinymodels.feature.home.ModelOption
import com.ai.tinymodels.feature.home.WeekBuckets
import java.time.LocalDate

/** A model from the curated recommendation catalog (see [RecommendedModels]). */
@Immutable
data class RecommendedModel(
    /** Localized tier label (Small / Medium / High). */
    @StringRes val tierRes: Int,
    val modelId: String,
    val fileName: String,
    val sizeBytes: Long,
    /** Localized model display name. */
    @StringRes val displayNameRes: Int,
    /** Hugging Face page URL — used for the gated-license "open model page" action. */
    val hfUrl: String,
    /** Model parameter count in billions, when known; drives `recommendedMaxParams`. */
    val parameterCountBillion: Double? = null,
    /** Container format used by the runtime (`.litertlm` or `.gguf`). */
    val format: ModelFormat = ModelFormat.LITERTLM,
    /** Hugging Face `libraryName` used by the model repository. */
    val libraryName: String = "litertlm"
)

@Immutable
data class DayActivityStats(
    val messagesSent: Int = 0,
    val chatsUsed: Int = 0,
    val estimatedTokens: Long = 0,
    val repliesWithSources: Int = 0
)

/** Aggregated usage stats for the dashboard. */
@Immutable
data class UsageStats(
    val totalChats: Int = 0,
    val totalTokens: Long = 0L,
    val modelsTried: Int = 0,
    /** Total messages across all chats. */
    val totalMessages: Int = 0,
    val weekEndDate: LocalDate = LocalDate.now(),
    /** Activity over the last seven local days, oldest first. */
    val weekActivity: List<DayActivityStats> = List(WeekBuckets.DAYS) { DayActivityStats() },
    /** Consecutive active days ending today (or yesterday). */
    val streakDays: Int = 0,
    /** Total compactions run across all chats. */
    val compactionsRun: Int = 0,
    /** Chats with web search enabled. */
    val webSearchChats: Int = 0,
    /** Most-chatted model id (short name shown), null when unknown. */
    val favoriteModel: String? = null,
    /** Full id of the most-chatted model, so Home can start a chat with it. */
    val favoriteModelId: String? = null
) {
    val weekCounts: List<Int>
        get() = weekActivity.map { it.messagesSent }

    val messagesThisWeek: Int
        get() = weekActivity.sumOf { it.messagesSent }
}

/** Storage breakdown for the dashboard. */
@Immutable
data class StorageBreakdown(
    val modelBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val totalBytes: Long = 0L
)

/** The last chat session, for the Resume button. */
@Immutable
data class LastChatSummary(
    val id: String,
    val title: String,
    val updatedAt: Long,
    /** Detected context window, when the chat actually knows it. */
    val contextTokens: Int? = null,
    /** Model the chat uses, so Home can label it without another query. */
    val modelId: String = "",
    /** Latest message text, for the Continue card's one-line preview. */
    val preview: String = ""
)

/** One downloaded model, summarized for the dashboard's "Your models" list. */
@Immutable
data class DownloadedModelInfo(
    val modelId: String,
    /** Display name — the repo's short name (after the last '/'). */
    val displayName: String,
    /** Total bytes of downloaded files for this model. */
    val sizeBytes: Long,
    /** Number of downloaded .litertlm files. */
    val fileCount: Int,
    val downloadedAt: Long,
    /** True when this is the last-used model. */
    val isLastUsed: Boolean,
    /** Container format of the model's first file, for the card's format chip. */
    val format: ModelFormat = ModelFormat.LITERTLM
)

/**
 * The single, immutable UI state for the Home tab. Branched on whether the
 * user has downloaded at least one model:
 *  - [FirstTime] — onboarding hero + capability verdict + recommended model.
 *  - [Dashboard] — launchpad with last-used model, stats, and storage.
 */
sealed interface HomeUiState {

    /** Device info still loading. */
    data object Loading : HomeUiState

    /** No models downloaded yet — onboarding layout. */
    data class FirstTime(
        val device: DeviceInfoState,
        val recommended: RecommendedModel?,
        val freeStorageBytes: Long,
        val modelOptions: List<ModelOption>
    ) : HomeUiState

    /** At least one model downloaded — dashboard layout. */
    data class Dashboard(
        val device: DeviceInfoState,
        val lastUsedModel: DownloadedModel?,
        /** The specific file of the last-used model, if resolvable. */
        val lastUsedFileName: String?,
        val lastChat: LastChatSummary?,
        val usage: UsageStats,
        val storage: StorageBreakdown,
        /** Average generation speed of the most recent session, if computable. */
        val tokensPerSecond: Float?,
        /** All downloaded models, newest first, for the "Your models" list. */
        val models: List<DownloadedModelInfo> = emptyList(),
        /** Global web-search gate, used to decide whether the quick action is shown. */
        val webSearchAvailable: Boolean = true,
        val modelPickerFiles: List<DownloadedModelFile> = emptyList()
    ) : HomeUiState
}
