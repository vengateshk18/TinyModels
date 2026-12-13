package com.ai.tinymodels.feature.chat.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.domain.model.ThinkingMode
import com.ai.tinymodels.feature.chat.model.BubbleStatus
import com.ai.tinymodels.feature.chat.model.ChatMessageContent

@Preview(widthDp = 390)
@Composable
private fun ThinkingStatesPreview() {
    TinyModelsTheme(ThemeMode.DARK, AppTheme.DRACULA, dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ThinkingModeOptions(ThinkingMode.ANSWER_ONLY, ThinkingMode.THINKING, true) {}
                ThinkingSample(BubbleStatus.PREPARING)
                ThinkingSample(BubbleStatus.THINKING, "These are sample details from the selected model.", true)
                ThinkingSample(BubbleStatus.DETAILS, "Details")
                ThinkingSample(BubbleStatus.INTERRUPTED, "Partial details")
                ThinkingSample(BubbleStatus.NO_ANSWER)
            }
        }
    }
}

@Preview(widthDp = 320, locale = "de", fontScale = 1.5f)
@Composable
private fun ThinkingCompactPreview() {
    TinyModelsTheme(ThemeMode.LIGHT, AppTheme.NORD, dynamicColor = false) {
        Surface {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ThinkingModeOptions(ThinkingMode.THINKING, null, false) {}
                ThinkingSample(BubbleStatus.THINKING)
                ThinkingSample(BubbleStatus.INTERRUPTED, "Details")
            }
        }
    }
}

@Preview(widthDp = 780, heightDp = 330)
@Composable
private fun ThinkingLandscapePreview() {
    TinyModelsTheme(ThemeMode.LIGHT, AppTheme.GITHUB, dynamicColor = false) {
        Surface {
            Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f)) {
                    ThinkingModeOptions(ThinkingMode.THINKING, ThinkingMode.ANSWER_ONLY, true) {}
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ThinkingSample(BubbleStatus.DETAILS, "Sample text for a long reply. ".repeat(40), true)
                    ThinkingSample(BubbleStatus.BROWSING)
                }
            }
        }
    }
}

@Composable
private fun ThinkingSample(status: BubbleStatus, details: String = "", expanded: Boolean = false) {
    ThinkingBlock(ChatMessageContent(details, "", status), expanded) {}
}
