package com.ai.tinymodels.feature.games

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.SentimentSatisfied
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.games.GameLevel

/** String resources for each [GameLevel]. */
internal object GameLevelCopy {
    fun name(level: GameLevel): Int = when (level) {
        GameLevel.EASY -> R.string.game_level_easy
        GameLevel.MEDIUM -> R.string.game_level_medium
        GameLevel.HARD -> R.string.game_level_hard
        GameLevel.MASTER -> R.string.game_level_master
    }

    fun description(level: GameLevel): Int = when (level) {
        GameLevel.EASY -> R.string.game_level_easy_detail
        GameLevel.MEDIUM -> R.string.game_level_medium_detail
        GameLevel.HARD -> R.string.game_level_hard_detail
        GameLevel.MASTER -> R.string.game_level_master_detail
    }

    fun icon(level: GameLevel): ImageVector = when (level) {
        GameLevel.EASY -> Icons.Filled.SentimentSatisfied
        GameLevel.MEDIUM -> Icons.Filled.Psychology
        GameLevel.HARD -> Icons.Filled.Bolt
        GameLevel.MASTER -> Icons.Filled.EmojiEvents
    }
}

/** How strongly the model plays: four cards and a line explaining the picked one. */
@Composable
internal fun GameLevelPicker(
    selected: GameLevel, enabled: Boolean, detail: (GameLevel) -> Int = GameLevelCopy::description, onSelect: (GameLevel) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.game_level_title), style = MaterialTheme.typography.titleSmall)
        ChoiceCards(
            GameLevel.entries.map { level ->
                SetupChoice(level, stringResource(GameLevelCopy.name(level))) { ink ->
                    Icon(GameLevelCopy.icon(level), null, Modifier.size(26.dp), tint = ink)
                }
            },
            selected = selected,
            enabled = enabled,
            onSelect = onSelect
        )
        Text(
            stringResource(detail(selected)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** The model's own one-line reason for its last move. */
@Composable
internal fun ModelSaysCard(text: String?) {
    AnimatedVisibility(!text.isNullOrBlank()) {
        Surface(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer
        ) {
            Row(
                Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(Icons.AutoMirrored.Filled.Chat, null, Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onTertiaryContainer)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.game_model_says), style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer)
                    Text(text.orEmpty(), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
            }
        }
    }
}
