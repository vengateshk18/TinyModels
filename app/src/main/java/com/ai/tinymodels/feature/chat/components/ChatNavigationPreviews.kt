package com.ai.tinymodels.feature.chat.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.domain.model.WebSearchResult
import com.ai.tinymodels.feature.chat.model.GenerationState
import com.ai.tinymodels.feature.chat.model.UiChatMessage

@Preview(widthDp = 320, heightDp = 560, fontScale = 2f, locale = "de")
@Composable
private fun ChatNavigationLargeTextPreview() {
    TinyModelsTheme(ThemeMode.LIGHT, AppTheme.NORD, dynamicColor = false) {
        Surface {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                MessageBubble(
                    message = UiChatMessage(
                        id = "example",
                        isUser = false,
                        text = "Stell dir einen kleinen Garten mitten in der Stadt vor.",
                        timestamp = 1L,
                        completedAt = 1940L,
                        webSearchSources = listOf(WebSearchResult("Example", "https://example.com", ""))
                    ),
                    modifier = Modifier.padding(horizontal = 16.dp),
                    onRegenerate = {},
                    onSpeak = {}
                )
                JumpToLatestButton(isWriting = true, onClick = {}, modifier = Modifier.padding(8.dp))
                val text = "Erzähl mir mehr."
                val draft = remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
                ChatInputBar(
                    generation = GenerationState.IDLE,
                    canSend = true,
                    onSend = { _, _ -> },
                    onStop = {},
                    draft = draft
                )
            }
        }
    }
}
