package com.ai.tinymodels.feature.widget

enum class WidgetDisplayState {
    GET_STARTED,
    READY,
    CONTINUE,
    UNAVAILABLE
}

data class WidgetUiState(
    val displayState: WidgetDisplayState,
    val downloadedModelCount: Int = 0,
    val lastChatTitle: String? = null,
    val lastChatId: String? = null
)

object WidgetStateResolver {
    fun resolve(
        downloadedModelCount: Int,
        lastChatTitle: String?,
        lastChatId: String? = null,
        appLockEnabled: Boolean = false
    ): WidgetUiState {
        val title = lastChatTitle?.trim()
        return when {
            downloadedModelCount <= 0 -> WidgetUiState(WidgetDisplayState.GET_STARTED)
            !appLockEnabled && !title.isNullOrBlank() -> WidgetUiState(
                displayState = WidgetDisplayState.CONTINUE,
                downloadedModelCount = downloadedModelCount,
                lastChatTitle = title,
                lastChatId = lastChatId
            )
            else -> WidgetUiState(
                displayState = WidgetDisplayState.READY,
                downloadedModelCount = downloadedModelCount
            )
        }
    }
}
