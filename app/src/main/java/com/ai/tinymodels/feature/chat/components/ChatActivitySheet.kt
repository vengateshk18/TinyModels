package com.ai.tinymodels.feature.chat.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.components.bottomSheetTopSafePadding
import com.ai.tinymodels.feature.chat.model.ChatUiState
import com.ai.tinymodels.feature.chat.model.ReplyInputs
import com.ai.tinymodels.feature.chat.model.ReplyOutcome
import com.ai.tinymodels.feature.chat.model.ReplyPhase
import com.ai.tinymodels.feature.chat.model.ReplyPreparation
import com.ai.tinymodels.feature.chat.model.ReplyStep
import com.ai.tinymodels.feature.chat.model.ReplyTimeline
import com.ai.tinymodels.feature.chat.model.SearchOutcome
import com.ai.tinymodels.feature.chat.model.activityElapsedMs
import com.ai.tinymodels.feature.chat.model.timelineDomains
import com.ai.tinymodels.feature.chat.model.timing
import java.text.NumberFormat
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatActivitySheet(state: ChatUiState, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = { WindowInsets(0) },
        modifier = Modifier.bottomSheetTopSafePadding()
    ) {
        // Keep the clock local: dismissing the sheet or finishing the turn stops the ticker.
        val timeline = state.replyTimeline
        val now by produceState(System.nanoTime(), timeline?.startedAtNanos, timeline?.activePhase) {
            while (timeline?.activePhase != null) {
                value = System.nanoTime()
                delay(100L)
            }
        }
        ChatActivityContent(timeline, now, onDismiss)
    }
}

@Composable
internal fun ChatActivityContent(timeline: ReplyTimeline?, now: Long, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    LazyColumn(
        modifier = Modifier.fillMaxWidth().windowInsetsPadding(
            WindowInsets.systemBars.union(WindowInsets.displayCutout)
                .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
        ),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)
    ) {
        item(key = "title") {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.chat_activity_title),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, stringResource(R.string.common_close))
                }
            }
        }
        if (timeline == null || timeline.steps.isEmpty()) {
            item(key = "empty") {
                Surface(color = colors.surfaceContainer, shape = MaterialTheme.shapes.extraLarge) {
                    Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Icon(Icons.Outlined.Timeline, null, Modifier.size(28.dp), tint = colors.primary)
                        Text(stringResource(R.string.chat_activity_empty), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        } else {
            item(key = "summary") { ActivitySummary(timeline, now) }
            timeline.inputs?.takeIf { it.hasVisibleInputs() }?.let { inputs ->
                item(key = "inputs") { ActivityInputs(inputs) }
            }
            timeline.inputs?.takeIf { it.hasAttachments }?.let { inputs ->
                item(key = "attachments") { AttachmentsRow(inputs) }
            }
            itemsIndexed(timeline.steps) { index, step ->
                val last = index == timeline.steps.lastIndex
                ActivityStepRow(
                    step = step,
                    elapsedMs = activityElapsedMs(step.startedAtNanos, step.durationMs, now),
                    last = last,
                    live = last && timeline.outcome == ReplyOutcome.RUNNING
                )
            }
            if (timeline.steps.any { it.phase == ReplyPhase.THINKING }) {
                item(key = "note") {
                    Text(
                        stringResource(R.string.chat_activity_timing),
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActivitySummary(timeline: ReplyTimeline, now: Long) {
    val timing = timeline.timing(now)
    val colors = MaterialTheme.colorScheme
    val tone = if (timeline.outcome == ReplyOutcome.FAILED) colors.error else colors.primary
    val (label, icon) = when (timeline.outcome) {
        ReplyOutcome.RUNNING -> R.string.chat_activity_live to null
        ReplyOutcome.COMPLETE -> R.string.chat_activity_complete to Icons.Outlined.CheckCircle
        ReplyOutcome.CANCELLED -> R.string.chat_activity_stopped to Icons.Outlined.StopCircle
        ReplyOutcome.FAILED -> R.string.chat_activity_failed to Icons.Outlined.ErrorOutline
    }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 22.dp),
        shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer
    ) {
        Column(
            Modifier.background(Brush.linearGradient(listOf(tone.copy(alpha = 0.12f), colors.surfaceContainer)))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            FlowRow(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    stringResource(R.string.chat_activity_latest), style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Row(
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (icon != null) Icon(icon, null, Modifier.size(17.dp), tint = tone)
                    else CircularProgressIndicator(Modifier.size(15.dp), color = tone, strokeWidth = 2.dp)
                    Text(stringResource(label), color = tone, style = MaterialTheme.typography.labelLarge)
                }
            }
            FlowRow(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DurationMetric(stringResource(R.string.chat_activity_total), timing.totalMs)
                timing.thinkingMs?.let { DurationMetric(stringResource(R.string.chat_thinking_label), it) }
            }
        }
    }
}

private fun ReplyInputs.hasVisibleInputs() =
    skills.isNotEmpty() || availableTools.isNotEmpty() ||
        hasSummary || hasCustomInstructions || webSourceCount > 0

@Composable
private fun ActivityInputs(inputs: ReplyInputs) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.surfaceContainer
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.chat_activity_inputs_title), modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold
            )
            if (inputs.skills.isNotEmpty()) {
                ActivityLabelGroup(stringResource(R.string.chat_activity_inputs_skills), inputs.skills)
            }
            if (inputs.availableTools.isNotEmpty()) {
                // These are the distinct identifiers offered to the model, not observed tool calls.
                ActivityLabelGroup(stringResource(R.string.chat_activity_inputs_tools), inputs.availableTools)
            }
            if (inputs.webSourceCount > 0) InputFact(stringResource(R.string.chat_activity_inputs_web_sources, inputs.webSourceCount))
            if (inputs.hasSummary) InputFact(stringResource(R.string.chat_activity_inputs_summary))
            if (inputs.hasCustomInstructions) InputFact(stringResource(R.string.chat_activity_inputs_instructions))
            Text(
                stringResource(R.string.chat_activity_inputs_note),
                modifier = Modifier.padding(top = 6.dp),
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun InputFact(text: String) {
    Text(text, modifier = Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun DurationMetric(label: String, ms: Long) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(activityTime(ms), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActivityStepRow(step: ReplyStep, elapsedMs: Long, last: Boolean, live: Boolean) {
    val colors = MaterialTheme.colorScheme
    val (label, icon) = when (step.phase) {
        ReplyPhase.PREPARING -> when (step.preparation) {
            ReplyPreparation.PROMPT_SENT -> R.string.chat_activity_prompt_sent
            ReplyPreparation.RESUMING -> R.string.chat_activity_resuming
            null -> R.string.chat_activity_preparing
        } to Icons.Outlined.Schedule
        ReplyPhase.SEARCHING -> {
            val caption = if (step.requestedUrl != null) R.string.chat_activity_opening else R.string.insights_searching
            caption to Icons.Outlined.Public
        }
        ReplyPhase.USING_TOOL -> R.string.chat_activity_tool to Icons.Outlined.Build
        ReplyPhase.THINKING -> R.string.chat_thinking_label to Icons.Outlined.Psychology
        ReplyPhase.RESPONDING -> R.string.chat_activity_responding to Icons.Outlined.Forum
    }
    Row(
        Modifier.fillMaxWidth().then(if (last) Modifier else Modifier.timelineLine(colors.outlineVariant)),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier.size(36.dp).background(if (live) colors.primary else colors.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, Modifier.size(19.dp), tint = if (live) colors.onPrimary else colors.onPrimaryContainer)
        }
        Column(Modifier.weight(1f).padding(top = 6.dp, bottom = 22.dp)) {
            FlowRow(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    if (step.phase == ReplyPhase.USING_TOOL) {
                        stringResource(label, com.ai.tinymodels.feature.chat.tools.toolTitle(step.toolName.orEmpty()))
                    } else {
                        stringResource(label)
                    },
                    modifier = Modifier.padding(end = 8.dp),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium
                )
                Text(
                    activityTime(elapsedMs),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (live) colors.primary else colors.onSurfaceVariant
                )
            }
            if (step.preparation == ReplyPreparation.PROMPT_SENT) {
                Text(
                    stringResource(R.string.chat_activity_waiting_for_model),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
                )
            }
            if (step.isModelRequestedWebStep()) {
                Text(
                    stringResource(R.string.chat_activity_model_requested),
                    style = MaterialTheme.typography.labelMedium, color = colors.primary
                )
            }
            if (step.phase == ReplyPhase.SEARCHING) SearchDetails(step)
        }
    }
}

/** The first point of the timeline: the photo and the files the answer is about. */
@Composable
private fun AttachmentsRow(inputs: ReplyInputs) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().timelineLine(colors.outlineVariant), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(36.dp).background(colors.tertiaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.AttachFile, null, Modifier.size(19.dp), tint = colors.onTertiaryContainer)
        }
        Column(Modifier.weight(1f).padding(top = 6.dp, bottom = 22.dp)) {
            Text(stringResource(R.string.chat_activity_attached), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
            if (inputs.photoCount > 0) InputFact(stringResource(R.string.chat_activity_inputs_photos, inputs.photoCount))
            if (inputs.documents.isNotEmpty()) ActivityLabelGroup(stringResource(R.string.documents_title), inputs.documents)
        }
    }
}

/** Leads from one point of the timeline to the next. */
private fun Modifier.timelineLine(color: Color) = drawBehind {
    val x = if (layoutDirection == LayoutDirection.Ltr) 18.dp.toPx() else size.width - 18.dp.toPx()
    drawLine(color, Offset(x, 36.dp.toPx()), Offset(x, size.height), 1.5.dp.toPx())
}

internal fun ReplyStep.isModelRequestedWebStep(): Boolean =
    phase == ReplyPhase.SEARCHING && (toolName == "web_search" || toolName == "open_page")

@Composable
private fun SearchDetails(step: ReplyStep) {
    val results = remember(step) { timelineDomains(step.results.map { it.url }) }
    val opened = remember(step) { timelineDomains(step.openedUrls) }
    val request = remember(step) { timelineDomains(listOfNotNull(step.requestedUrl)).firstOrNull() }
    val colors = MaterialTheme.colorScheme
    val query = step.query?.trim()?.takeIf { it.isNotEmpty() } ?: request?.takeIf { opened.isEmpty() }
    if (query != null) {
        Text(
            query, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
    if (opened.isNotEmpty()) ActivityLabelGroup(stringResource(R.string.chat_activity_opened), opened)
    if (results.isNotEmpty()) ActivityLabelGroup(stringResource(R.string.chat_activity_results), results)
    val outcome = when (step.searchOutcome) {
        SearchOutcome.FAILED -> R.string.chat_activity_error
        SearchOutcome.BLOCKED -> R.string.chat_activity_blocked
        SearchOutcome.EMPTY -> R.string.chat_activity_no_results
        SearchOutcome.FOUND, null -> null
    }
    if (outcome != null) {
        Text(
            stringResource(outcome), style = MaterialTheme.typography.labelLarge,
            color = if (step.searchOutcome == SearchOutcome.EMPTY) colors.onSurfaceVariant else colors.error,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActivityLabelGroup(label: String, labels: List<String>) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            labels.forEach { value ->
                Text(
                    value, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.background(colors.surfaceContainerHigh, MaterialTheme.shapes.small)
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun activityTime(ms: Long): String {
    if (ms < 1_000L) return stringResource(R.string.insights_millis, ms)
    val locale = LocalResources.current.configuration.locales[0]
    val format = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 } }
    return stringResource(R.string.insights_seconds, format.format(ms / 1_000.0))
}
