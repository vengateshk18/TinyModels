package com.ai.tinymodels.feature.chat.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.chat.model.BubbleStatus
import com.ai.tinymodels.feature.chat.model.ChatMessageContent

/** A compact status line becomes a disclosure only when there is text the user can see. */
@Composable
internal fun ThinkingBlock(
    content: ChatMessageContent,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val status = content.status ?: return
    val canExpand = content.thinking.isNotBlank()
    val colors = MaterialTheme.colorScheme
    val active = status == BubbleStatus.THINKING
    val tone by animateColorAsState(
        targetValue = when (status) {
            BubbleStatus.INTERRUPTED, BubbleStatus.NO_ANSWER -> colors.error
            BubbleStatus.DETAILS -> colors.onSurfaceVariant
            else -> colors.primary
        },
        animationSpec = tween(200),
        label = "thinkingTone"
    )
    val photoLabel = content.photoPercent?.let { stringResource(R.string.chat_activity_reading_photo, it) }
    val label = photoLabel ?: stringResource(when (status) {
        BubbleStatus.PREPARING -> R.string.chat_activity_preparing
        BubbleStatus.BROWSING -> R.string.thinking_browsing
        BubbleStatus.RESPONDING -> R.string.chat_activity_responding
        BubbleStatus.THINKING -> if (canExpand) R.string.chat_thinking_label else R.string.thinking_hidden
        BubbleStatus.DETAILS -> R.string.thinking_details
        BubbleStatus.INTERRUPTED -> R.string.thinking_interrupted
        BubbleStatus.NO_ANSWER -> R.string.thinking_no_answer
    })
    val action = if (canExpand) {
        val state = stringResource(if (expanded) R.string.thinking_expanded else R.string.thinking_collapsed)
        Modifier.semantics { stateDescription = state }
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(if (expanded) R.string.chat_thinking_hide else R.string.chat_thinking_show),
                onClick = onToggle
            )
    } else Modifier

    Surface(
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().then(action).heightIn(min = 52.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier.size(34.dp).background(tone.copy(alpha = 0.10f), CircleShape)
                        .clearAndSetSemantics {},
                    contentAlignment = Alignment.Center
                ) {
                    when (status) {
                        BubbleStatus.THINKING -> AiThinkingIcon(tint = tone, size = 22.dp)
                        BubbleStatus.PREPARING, BubbleStatus.RESPONDING -> CircularProgressIndicator(
                            Modifier.size(17.dp), strokeWidth = 2.dp, color = tone
                        )
                        BubbleStatus.BROWSING -> Icon(Icons.Outlined.Public, null, tint = tone)
                        BubbleStatus.DETAILS -> Icon(Icons.Outlined.Psychology, null, tint = tone)
                        BubbleStatus.INTERRUPTED -> Icon(Icons.Outlined.StopCircle, null, tint = tone)
                        BubbleStatus.NO_ANSWER -> Icon(Icons.Outlined.Info, null, tint = tone)
                    }
                }
                Text(
                    label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium,
                    color = tone, modifier = Modifier.weight(1f).semantics {
                        // A screen reader would otherwise speak every percent.
                        if (photoLabel == null) liveRegion = LiveRegionMode.Polite
                    }
                )
                if (canExpand) {
                    val angle by animateFloatAsState(
                        if (expanded) 180f else 0f, tween(200), label = "thinkingDisclosure"
                    )
                    Icon(Icons.Default.ExpandMore, null, Modifier.rotate(angle), tint = colors.onSurfaceVariant)
                }
            }
            // Do not use an exit animation: hiding details immediately removes them from TalkBack
            // and preserves the two-frame anchoring contract of the reversed message list.
            content.expandedText(expanded)?.let { text ->
                ThinkingDetails(text, active)
            }
        }
    }
}

/** Keep long reasoning inside a scrollable window. Never pull a reader back to the live tail. */
@Composable
private fun ThinkingDetails(text: String, active: Boolean) {
    val scroll = rememberScrollState()
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.32f).coerceIn(92f, 256f).dp
    LaunchedEffect(active, scroll) {
        if (!active) return@LaunchedEffect
        var previousMax = 0
        snapshotFlow { scroll.maxValue }.collect { max ->
            if (max != Int.MAX_VALUE) {
                if (max > previousMax && !scroll.isScrollInProgress && scroll.value >= previousMax) {
                    scroll.scrollTo(max)
                }
                previousMax = max
            }
        }
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
            .heightIn(max = maxHeight).verticalScroll(scroll)
    )
}
