package com.ai.tinymodels.feature.chat.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.Balance
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatStarters(onSelect: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val topInset = (maxHeight * 0.08f).coerceIn(8.dp, 52.dp)
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, top = topInset, bottom = 24.dp)
        ) {
            ChatStarterAvatar(Modifier.padding(start = 12.dp))
            Text(
                stringResource(R.string.chat_starters_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                modifier = Modifier.padding(start = 6.dp, top = 24.dp, bottom = 18.dp).semantics { heading() }
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                maxItemsInEachRow = 2
            ) {
                StarterChip(R.string.starter_quiz, R.string.prompt_quiz, Icons.Outlined.Quiz, colors.primary, onSelect)
                StarterChip(R.string.starter_plan, R.string.prompt_plan, Icons.Outlined.EventNote, colors.tertiary, onSelect)
                StarterChip(R.string.starter_simplify, R.string.prompt_simplify, Icons.Outlined.Lightbulb, colors.secondary, onSelect)
                StarterChip(R.string.starter_reply, R.string.prompt_reply, Icons.AutoMirrored.Outlined.Reply, colors.primary, onSelect)
                StarterChip(R.string.starter_compare, R.string.prompt_compare, Icons.Outlined.Balance, colors.tertiary, onSelect)
                StarterChip(R.string.starter_riddle, R.string.prompt_riddle, Icons.Outlined.Extension, colors.secondary, onSelect)
            }
        }
    }
}

@Composable
private fun StarterChip(
    label: Int,
    prompt: Int,
    icon: ImageVector,
    tint: Color,
    onSelect: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val starter = stringResource(prompt)
    Surface(
        onClick = { onSelect(starter) },
        shape = CircleShape,
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.4f))
    ) {
        Row(
            Modifier.heightIn(min = 40.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(icon, null, Modifier.size(17.dp), tint = tint)
            Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Preview(widthDp = 390, heightDp = 580)
@Composable
private fun ChatLaunchpadLightPreview() {
    TinyModelsTheme(ThemeMode.LIGHT, AppTheme.GITHUB, dynamicColor = false) {
        Surface { ChatStarters {} }
    }
}

@Preview(widthDp = 390, heightDp = 580)
@Composable
private fun ChatLaunchpadDarkPreview() {
    TinyModelsTheme(ThemeMode.DARK, AppTheme.DRACULA, dynamicColor = false) {
        Surface { ChatStarters {} }
    }
}

@Preview(widthDp = 320, heightDp = 610, locale = "de", fontScale = 1.3f)
@Composable
private fun ChatLaunchpadCompactPreview() {
    TinyModelsTheme(ThemeMode.LIGHT, AppTheme.NORD, dynamicColor = false) {
        Surface { ChatStarters {} }
    }
}
