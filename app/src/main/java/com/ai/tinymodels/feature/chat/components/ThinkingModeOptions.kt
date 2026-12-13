package com.ai.tinymodels.feature.chat.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.model.ThinkingMode

/** Selecting a mode edits the sheet draft, not the running session or the global default. */
@Composable
internal fun ThinkingModeOptions(
    defaultMode: ThinkingMode,
    selected: ThinkingMode?,
    showThinking: Boolean,
    onSelect: (ThinkingMode?) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val first = stringResource(R.string.thinking_first)
    val direct = stringResource(R.string.thinking_direct)
    val follow = stringResource(R.string.thinking_follow, if (defaultMode.thinkingEnabled) first else direct)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Psychology, null, tint = colors.primary)
            Text(
                stringResource(R.string.thinking_mode),
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() }
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ModeChoice(follow, selected == null) { onSelect(null) }
            ModeChoice(first, selected == ThinkingMode.THINKING) { onSelect(ThinkingMode.THINKING) }
            ModeChoice(direct, selected == ThinkingMode.ANSWER_ONLY) { onSelect(ThinkingMode.ANSWER_ONLY) }
        }
        Text(
            stringResource(R.string.thinking_room_help),
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
        )
        if (!showThinking) {
            Text(
                stringResource(R.string.thinking_room_hidden),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ModeChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val surface by animateColorAsState(
        if (selected) colors.primaryContainer else colors.surfaceContainerHigh, label = "thinkingSelection"
    )
    val ink = if (selected) colors.onPrimaryContainer else colors.onSurface
    Surface(color = surface, shape = MaterialTheme.shapes.large) {
        Row(
            modifier = Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick)
                .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RadioButton(
                selected, onClick = null,
                colors = RadioButtonDefaults.colors(selectedColor = ink, unselectedColor = colors.onSurfaceVariant)
            )
            Text(label, style = MaterialTheme.typography.labelLarge, color = ink)
        }
    }
}
