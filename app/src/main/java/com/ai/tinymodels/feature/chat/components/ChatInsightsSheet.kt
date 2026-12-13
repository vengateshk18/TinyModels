package com.ai.tinymodels.feature.chat.components

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.components.bottomSheetTopSafePadding
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.feature.chat.model.ChatUiState
import com.ai.tinymodels.feature.chat.model.ConversationTotals
import com.ai.tinymodels.feature.chat.model.ModelChipState
import com.ai.tinymodels.feature.chat.model.ReplyStats
import com.ai.tinymodels.feature.chat.model.conversationTotals
import com.ai.tinymodels.feature.chat.model.estimatedTextTokens
import com.ai.tinymodels.feature.chat.model.latestReplyStats
import com.ai.tinymodels.feature.chat.model.usageFraction
import java.text.NumberFormat
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatInsightsSheet(
    state: ChatUiState,
    files: List<DownloadedModelFile>,
    onCompact: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = { WindowInsets(0) },
        modifier = Modifier.bottomSheetTopSafePadding()
    ) {
        ChatInsightsContent(state, files, onCompact, onDismiss)
    }
}

@Composable
internal fun ChatInsightsContent(
    state: ChatUiState,
    files: List<DownloadedModelFile>,
    onCompact: () -> Unit,
    onDismiss: () -> Unit
) {
    val model = state.model as? ModelChipState.Ready
    val file = files.firstOrNull { model?.modelId == it.modelId && model.fileName == it.fileName }
    // Streaming updates replace only the final item. Reuse the prefix totals rather
    // than building a set of source URLs for every token of a long reply.
    val history = if (state.messages.lastOrNull()?.isStreaming == true) {
        state.messages.subList(0, state.messages.lastIndex)
    } else state.messages
    val totals = remember(history) { conversationTotals(history) }
    var showContext by rememberSaveable(state.activeChatId) { mutableStateOf(false) }
    var showModel by rememberSaveable(state.activeChatId) { mutableStateOf(false) }
    var showMessages by rememberSaveable(state.activeChatId) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.fillMaxWidth().windowInsetsPadding(
            WindowInsets.systemBars.union(WindowInsets.displayCutout)
                .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
        ),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "title") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(
                        stringResource(R.string.insights_title), style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() }
                    )
                    state.chats.firstOrNull { it.id == state.activeChatId }?.title?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, stringResource(R.string.common_close)) }
            }
        }
        item(key = "context") {
            ContextCard(state, showContext, { showContext = !showContext }, onCompact)
        }
        state.latestReplyStats()?.let { stats ->
            item(key = "latest") { LatestReplyCard(stats) }
        }
        item(key = "conversation") { ConversationCard(totals) }
        if (model != null) {
            item(key = "settings") {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
                        ExpandRow(R.string.insights_details, Icons.Outlined.Memory, showModel) { showModel = !showModel }
                        Text(
                            model.fileName?.substringAfterLast('/') ?: model.modelId,
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium
                        )
                        val format = model.fileName?.let { ModelFormat.fromFileName(it).displayName }
                        val size = file?.sizeBytes?.takeIf { it > 0 }?.let { Formatters.formatBytes(it, LocalResources.current) }
                        Text(
                            listOfNotNull(model.backendLabel, format, size).joinToString("  ·  "),
                            style = MaterialTheme.typography.labelLarge, color = colors.primary,
                            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                        )
                        if (showModel) {
                            Detail(stringResource(R.string.downloaded_file_model_id), model.modelId)
                            Detail(stringResource(R.string.chat_settings_backend), model.backendLabel)
                            Detail(stringResource(R.string.models_card_vision_chip), yesNo(state.isVisionModel))
                            Detail(stringResource(R.string.chat_options_web_search), yesNo(state.webSearchAvailable && state.webSearchEnabled))
                            Detail(stringResource(R.string.chat_thinking_label), yesNo(state.thinkingMode.thinkingEnabled))
                            with(state.inferenceSettings) {
                                Detail(stringResource(R.string.chat_settings_temperature), number(temperature))
                                Detail(stringResource(R.string.chat_settings_top_k), number(topK))
                                Detail(stringResource(R.string.chat_settings_top_p), number(topP))
                            }
                        }
                    }
                }
            }
        }
        if (state.showTokenCounts && totals.prompts + totals.replies > 0) {
            item(key = "breakdown") {
                Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
                    Box(Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
                        ExpandRow(R.string.insights_breakdown, Icons.Outlined.Numbers, showMessages) {
                            showMessages = !showMessages
                        }
                    }
                }
            }
            if (showMessages) {
                itemsIndexed(history, key = { _, msg -> "message:" + msg.id }) { index, message ->
                    if (message.isUser || message.estimatedTextTokens() > 0) {
                        Box(Modifier.padding(horizontal = 18.dp)) {
                            Detail(
                                stringResource(
                                    if (message.isUser) R.string.insights_per_prompt else R.string.insights_per_reply,
                                    index + 1
                                ),
                                stringResource(R.string.chat_room_tokens_label, message.estimatedTextTokens())
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContextCard(state: ChatUiState, expanded: Boolean, onToggle: () -> Unit, onCompact: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val used = state.contextUsage.usedTokens.coerceAtLeast(0)
    val capacity = state.maxContextTokens
    val fraction = usageFraction(used, capacity)
    val accent = when {
        fraction >= 0.9f -> colors.error
        fraction >= 0.8f -> colors.tertiary
        else -> colors.primary
    }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.12f), colors.surfaceContainer)))
                .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 6.dp)
        ) {
            Text(
                stringResource(R.string.insights_context), style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() }
            )
            if (capacity > 0) {
                AdaptivePair({
                    Text(
                        stringResource(R.string.common_percent, (fraction * 100).roundToInt()),
                        style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = accent
                    )
                }) {
                    Column {
                        Text(
                            stringResource(R.string.chat_room_tokens_used_of_total, used, capacity),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            stringResource(R.string.insights_remaining, number((capacity - used).coerceAtLeast(0))),
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
                        )
                    }
                }
                UsageMeter(fraction, accent, colors.outlineVariant)
            } else {
                Text(stringResource(R.string.common_unknown), style = MaterialTheme.typography.titleMedium)
            }
            ExpandRow(R.string.insights_management, Icons.Outlined.Layers, expanded, onToggle)
            if (expanded) {
                Detail(
                    stringResource(R.string.chat_room_compactions_run),
                    pluralStringResource(R.plurals.chat_room_compactions_count, state.compactionCount, state.compactionCount)
                )
                Detail(
                    stringResource(R.string.chat_room_compacted_summary),
                    state.compactedSummary?.let { stringResource(R.string.chat_room_summary_present, it.length) }
                        ?: stringResource(R.string.chat_room_summary_none)
                )
                Text(
                    stringResource(R.string.chat_room_context_explainer, 90),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                Button(
                    onClick = onCompact,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    enabled = state.canSend && !state.isCompacting && state.activeChatId != null && used > 0
                ) {
                    Text(stringResource(if (state.isCompacting) R.string.chat_room_compacting else R.string.chat_room_compact_conversation))
                }
                Text(
                    text = state.compactionMessage ?: stringResource(R.string.chat_room_compact_hint),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }
    }
}

@Composable
private fun UsageMeter(fraction: Float, accent: Color, track: Color) {
    val progress by animateFloatAsState(fraction, label = "Context usage")
    Canvas(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(24.dp)) {
        val bars = 40
        val step = size.width / bars
        repeat(bars) { index ->
            val x = (index + 0.5f) * step
            val width = step * 0.55f
            val inset = width / 2 + if (index % 4 == 0) 0f else size.height * 0.12f
            val color = if (index + 0.5f <= progress * bars) accent else track
            drawLine(color, Offset(x, inset), Offset(x, size.height - inset), width, StrokeCap.Round)
        }
    }
}

@Composable
private fun LatestReplyCard(stats: ReplyStats) {
    StatsCard(R.string.insights_latest, Icons.Outlined.Bolt) {
        AdaptivePair(
            { Stat(R.string.insights_first, stats.firstAnswerMs?.let { duration(it) } ?: stringResource(R.string.common_unknown)) },
            { Stat(R.string.insights_generation, duration(stats.generationMs)) }
        )
        AdaptivePair(
            { Stat(R.string.insights_rate, number(stats.estimatedTokensPerSecond)) },
            { Stat(R.string.insights_token_count, number(stats.estimatedTokens)) }
        )
        Text(
            stringResource(R.string.insights_timing_note),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ConversationCard(totals: ConversationTotals) {
    val colors = MaterialTheme.colorScheme
    StatsCard(R.string.insights_conversation, Icons.Outlined.Forum) {
        AdaptivePair(
            { Stat(R.string.insights_prompts, number(totals.prompts)) },
            { Stat(R.string.insights_replies, number(totals.replies)) }
        )
        val total = totals.inputTokens + totals.outputTokens
        if (total > 0) {
            Detail(stringResource(R.string.insights_tokens), number(total))
            Row(Modifier.fillMaxWidth().height(8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (totals.inputTokens > 0) Box(
                    Modifier.weight(totals.inputTokens.toFloat()).height(8.dp).background(colors.primary, RoundedCornerShape(4.dp))
                )
                if (totals.outputTokens > 0) Box(
                    Modifier.weight(totals.outputTokens.toFloat()).height(8.dp).background(colors.tertiary, RoundedCornerShape(4.dp))
                )
            }
            AdaptivePair(
                { TokenLegend(R.string.insights_prompts, totals.inputTokens, colors.primary) },
                { TokenLegend(R.string.insights_replies, totals.outputTokens, colors.tertiary) }
            )
        }
        Detail(stringResource(R.string.insights_photos), number(totals.photos))
        Detail(stringResource(R.string.home_recap_sourced_replies), number(totals.sourcedReplies))
        Detail(stringResource(R.string.insights_sources), number(totals.distinctSources))
    }
}

@Composable
private fun StatsCard(@StringRes title: Int, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    stringResource(title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() }
                )
            }
            content()
        }
    }
}

@Composable
private fun ExpandRow(@StringRes title: Int, icon: ImageVector, expanded: Boolean, toggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .semantics {
                if (expanded) collapse { toggle(); true } else expand { toggle(); true }
            }
            .clickable(role = Role.Button, onClick = toggle),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            value, style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f), textAlign = TextAlign.End
        )
    }
}

@Composable
private fun AdaptivePair(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        val textScale = LocalDensity.current.fontScale * MaterialTheme.typography.titleMedium.fontSize.value / 16f
        if (maxWidth < 240.dp * textScale) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { first(); second() }
        } else {
            Row(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f)) { first() }
                Box(Modifier.weight(1f)) { second() }
            }
        }
    }
}

@Composable
private fun Stat(@StringRes label: Int, value: String) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TokenLegend(@StringRes label: Int, count: Long, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.semantics(mergeDescendants = true) {}
    ) {
        Box(Modifier.size(8.dp).background(color, RoundedCornerShape(4.dp)))
        Text(stringResource(label) + " " + number(count), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun yesNo(yes: Boolean) = stringResource(if (yes) R.string.common_yes else R.string.common_no)

@Composable
private fun number(value: Number): String {
    val locale = LocalResources.current.configuration.locales[0]
    val format = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 } }
    return format.format(value)
}

@Composable
private fun duration(ms: Long) =
    if (ms < 1_000) stringResource(R.string.insights_millis, ms)
    else stringResource(R.string.insights_seconds, number(ms / 1_000.0))
