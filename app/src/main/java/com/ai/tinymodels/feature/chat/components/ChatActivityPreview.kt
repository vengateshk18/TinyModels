package com.ai.tinymodels.feature.chat.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.domain.model.WebSearchResult
import com.ai.tinymodels.feature.chat.model.ReplyOutcome
import com.ai.tinymodels.feature.chat.model.ReplyPhase
import com.ai.tinymodels.feature.chat.model.ReplyStep
import com.ai.tinymodels.feature.chat.model.ReplyTimeline
import com.ai.tinymodels.feature.chat.model.SearchOutcome

@Preview(widthDp = 390)
@Composable
private fun ActivityDarkPreview() {
    TinyModelsTheme(ThemeMode.DARK, AppTheme.DRACULA, dynamicColor = false) {
        ActivitySample(ReplyOutcome.COMPLETE)
    }
}

@Preview(widthDp = 390)
@Composable
private fun ActivityLightPreview() {
    TinyModelsTheme(ThemeMode.LIGHT, AppTheme.GITHUB, dynamicColor = false) {
        ActivitySample(ReplyOutcome.RUNNING)
    }
}

@Preview(widthDp = 320, locale = "de", fontScale = 1.5f)
@Composable
private fun ActivityCompactPreview() {
    TinyModelsTheme(ThemeMode.LIGHT, AppTheme.NORD, dynamicColor = false) {
        ActivitySample(ReplyOutcome.CANCELLED)
    }
}

@Composable
private fun ActivitySample(outcome: ReplyOutcome) {
    val timeline = ReplyTimeline(
        startedAtNanos = 0L,
        steps = listOf(
            ReplyStep(ReplyPhase.PREPARING, 0L, durationMs = 180),
            ReplyStep(
                ReplyPhase.SEARCHING, 180_000_000L, durationMs = 1_560, query = "How do lunar eclipses work?",
                results = listOf(
                    WebSearchResult("NASA", "https://science.nasa.gov/moon/", ""),
                    WebSearchResult("ESA", "https://www.esa.int/", "")
                ),
                openedUrls = listOf("https://science.nasa.gov/moon/"),
                searchOutcome = SearchOutcome.FOUND
            ),
            ReplyStep(ReplyPhase.PREPARING, 1_740_000_000L, durationMs = 340),
            ReplyStep(ReplyPhase.THINKING, 2_080_000_000L, durationMs = 2_840),
            ReplyStep(
                ReplyPhase.RESPONDING, 4_920_000_000L,
                durationMs = if (outcome == ReplyOutcome.RUNNING) null else 4_230
            )
        ),
        outcome = outcome
    )
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        ChatActivityContent(timeline, now = 7_670_000_000L, onDismiss = {})
    }
}
