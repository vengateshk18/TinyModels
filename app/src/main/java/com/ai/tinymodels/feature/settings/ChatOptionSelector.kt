package com.ai.tinymodels.feature.settings

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R

internal data class ChatOption<T>(
    val value: T,
    val icon: ImageVector,
    @StringRes val title: Int,
    @StringRes val description: Int,
    val recommended: Boolean = false
)

/** Use all available width on wide windows, but don't squeeze large text into narrow columns. */
internal fun showChatOptionsSideBySide(widthDp: Float, textScale: Float) =
    widthDp >= 540f && widthDp >= 480f * textScale

@Composable
internal fun <T> ChatOptionSelector(
    @StringRes heading: Int,
    selected: T,
    choices: List<ChatOption<T>>,
    onSelect: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(heading),
            modifier = Modifier.padding(start = 4.dp).semantics { heading() },
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // App typography scales independently of Android's accessibility setting.
            val textScale = LocalDensity.current.fontScale * MaterialTheme.typography.bodyMedium.fontSize.value / 14f
            val wide = showChatOptionsSideBySide(maxWidth.value, textScale)
            val stackDetails = maxWidth.value < 220f * textScale
            val group = Modifier.fillMaxWidth().selectableGroup()
            val space = Arrangement.spacedBy(10.dp)
            if (wide) {
                Row(group.height(IntrinsicSize.Min), horizontalArrangement = space) {
                    choices.forEach { option ->
                        ChoiceCard(
                            option, selected == option.value, stacked = true,
                            modifier = Modifier.weight(1f).fillMaxHeight(), onSelect = onSelect
                        )
                    }
                }
            } else {
                Column(group, verticalArrangement = space) {
                    choices.forEach { option ->
                        ChoiceCard(
                            option, selected == option.value, stacked = stackDetails,
                            modifier = Modifier.fillMaxWidth(), onSelect = onSelect
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> ChoiceCard(
    option: ChatOption<T>,
    selected: Boolean,
    stacked: Boolean,
    modifier: Modifier,
    onSelect: (T) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(
        if (selected) lerp(colors.surfaceContainerLowest, colors.primaryContainer, .42f)
        else colors.surfaceContainerLowest, tween(180), label = "Choice surface"
    )
    val outline by animateColorAsState(
        if (selected) colors.primary else colors.outlineVariant.copy(alpha = .55f),
        tween(180), label = "Choice outline"
    )
    Surface(
        modifier = modifier.heightIn(min = 64.dp),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(if (selected) 2.dp else 1.dp, outline),
        color = background,
        contentColor = colors.onSurface
    ) {
        val hitArea = Modifier
            .selectable(selected, role = Role.RadioButton, onClick = { if (!selected) onSelect(option.value) })
            .padding(14.dp)
        if (stacked) {
            Column(hitArea, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    OptionIcon(option.icon, selected)
                    Spacer(Modifier.weight(1f))
                    ChatOptionMark(selected)
                }
                OptionDetails(option)
            }
        } else {
            Row(
                hitArea,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OptionIcon(option.icon, selected)
                OptionDetails(option, Modifier.weight(1f))
                ChatOptionMark(selected)
            }
        }
    }
}

@Composable
private fun OptionIcon(icon: ImageVector, selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    val iconColor by animateColorAsState(
        if (selected) colors.primary else colors.surfaceContainerHigh,
        tween(180), label = "Choice icon background"
    )
    Box(Modifier.size(42.dp).background(iconColor, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = if (selected) colors.onPrimary else colors.onSurfaceVariant
        )
    }
}

@Composable
private fun OptionDetails(option: ChatOption<*>, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(option.title), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            if (option.recommended) {
                Text(
                    stringResource(R.string.settings_chat_recommended),
                    Modifier.background(colors.tertiaryContainer, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onTertiaryContainer
                )
            }
        }
        Text(
            stringResource(option.description),
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

/** One visible mark; the whole card, not this decorative glyph, owns accessibility focus. */
@Composable
internal fun ChatOptionMark(selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    val progress by animateFloatAsState(if (selected) 1f else 0f, tween(160), label = "Choice check")
    Box(
        Modifier.size(22.dp)
            .border(1.5.dp, if (selected) colors.primary else colors.outline, CircleShape)
            .background(colors.primary.copy(alpha = progress), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Rounded.Check,
            contentDescription = null,
            modifier = Modifier.size(16.dp).graphicsLayer {
                scaleX = progress
                scaleY = progress
                alpha = progress
            },
            tint = colors.onPrimary
        )
    }
}
