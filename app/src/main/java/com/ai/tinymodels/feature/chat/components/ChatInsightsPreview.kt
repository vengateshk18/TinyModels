package com.ai.tinymodels.feature.chat.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.domain.model.WebSearchResult
import com.ai.tinymodels.feature.chat.model.ChatUiState
import com.ai.tinymodels.feature.chat.model.ContextUsage
import com.ai.tinymodels.feature.chat.model.ModelChipState
import com.ai.tinymodels.feature.chat.model.ReplyStats
import com.ai.tinymodels.feature.chat.model.UiChatMessage

@Preview(widthDp = 390, heightDp = 1090)
@Composable
private fun ChatInsightsDarkPreview() {
    TinyModelsTheme(ThemeMode.DARK, AppTheme.DRACULA, dynamicColor = false) { InsightsSample() }
}

@Preview(widthDp = 390, heightDp = 1090)
@Composable
private fun ChatInsightsLightPreview() {
    TinyModelsTheme(ThemeMode.LIGHT, AppTheme.GITHUB, dynamicColor = false) { InsightsSample() }
}

@Preview(widthDp = 320, heightDp = 1320, fontScale = 1.5f, locale = "de")
@Composable
private fun ChatInsightsCompactPreview() {
    TinyModelsTheme(ThemeMode.LIGHT, AppTheme.NORD, dynamicColor = false) { InsightsSample() }
}

@Composable
private fun InsightsSample() {
    val state = ChatUiState(
        model = ModelChipState.Ready("google/gemma", "GPU", "Gemma-4-E2B-it.litertlm"),
        messages = (1..5).flatMap { index ->
            listOf(
                UiChatMessage("p$index", true, "Prompt", tokenCount = 56, imagePath = if (index == 1) "photo" else null),
                UiChatMessage(
                    "a$index", false, "Reply", tokenCount = 268,
                    webSearchSources = if (index > 3) listOf(WebSearchResult("Source", "source$index", "")) else emptyList()
                )
            )
        },
        activeChatId = "preview",
        contextUsage = ContextUsage(usedTokens = 2864, maxTokens = 8192),
        lastReplyStats = ReplyStats("a5", 435, 14132, 268),
        showTokenCounts = true
    )
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column {
            ChatRoomHeader(state, searching = false, onBack = {}, onInsights = {}, onSettings = {})
            ChatInsightsContent(state, files = emptyList(), onCompact = {}, onDismiss = {})
        }
    }
}
