package com.ai.tinymodels.feature.server

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.Formatters
import kotlin.math.roundToInt

/** What a client can ask for right now. The model decides the first three, downloads the others. */
internal data class ServerAbilities(
    val photos: Boolean = false, val tools: Boolean = false, val thinking: Boolean = false,
    val images: Boolean = false, val voices: Boolean = false, val search: Boolean = false
)

/** A titled group of rows. */
@Composable
internal fun ServerSection(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.padding(start = 2.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
internal fun IconTile(icon: ImageVector) {
    val colors = LocalServerDetailColors.current
    Box(Modifier.size(42.dp).background(colors.selected.container, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(22.dp), tint = colors.selected.content)
    }
}

/** An icon, two lines of text and something at the end. */
@Composable
internal fun ServerRow(
    icon: ImageVector, title: String, body: String?, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, end: (@Composable () -> Unit)? = null
) {
    val colors = LocalServerDetailColors.current
    val content = @Composable {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (body != null) Text(body, style = MaterialTheme.typography.bodySmall, color = colors.soft)
            }
            end?.invoke()
        }
    }
    val shape = RoundedCornerShape(16.dp); val border = BorderStroke(1.dp, colors.line)
    if (onClick == null) Surface(modifier.fillMaxWidth(), shape = shape, color = colors.card, contentColor = colors.ink, border = border) { content() }
    else Surface(onClick, modifier.fillMaxWidth(), shape = shape, color = colors.card, contentColor = colors.ink, border = border) { content() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ModelCard(view: ServerDetailModel, running: Boolean, showProgress: Boolean, onPick: () -> Unit, onRetry: (ServerModel) -> Unit) {
    val colors = LocalServerDetailColors.current
    val model = view.model
    val failed = view.phase == ServerDetailModelPhase.LOAD_FAILED && model != null
    val title = when (view.phase) {
        ServerDetailModelPhase.SWITCHING -> stringResource(R.string.server_switching_named, requireNotNull(model).name)
        ServerDetailModelPhase.NO_ACTIVE -> stringResource(R.string.server_no_active_model)
        else -> model?.name ?: stringResource(R.string.server_model_pick)
    }
    val showChange = !failed && (view.canPick || view.phase == ServerDetailModelPhase.SETUP || view.phase == ServerDetailModelPhase.READY || view.phase == ServerDetailModelPhase.SWITCHING)
    ServerSection(stringResource(if (running) R.string.server_current_model else R.string.server_model)) {
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = colors.card, contentColor = colors.ink, border = BorderStroke(1.dp, if (failed) colors.error else colors.line)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Filled.ViewInAr)
                    Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        ServerStateTitle(title) { Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (failed) colors.error else colors.ink) }
                        if (model != null) Text(variantLabel(model), Modifier.testTag("server-model-details"), style = MaterialTheme.typography.bodySmall, color = colors.soft)
                    }
                    if (showChange) OutlinedButton(
                        onPick, Modifier.heightIn(min = 48.dp).testTag("server-model"), enabled = view.canPick, shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (view.canPick) colors.accent else colors.line), colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.accent)
                    ) { Text(stringResource(if (model == null) R.string.server_choose else R.string.server_motion_change), fontWeight = FontWeight.SemiBold) }
                }
                if (showProgress) ServerMotionMeter(title, Modifier.testTag("server-model-progress"))
                if (failed && model != null) {
                    Text(stringResource(R.string.server_motion_recovery_hint), style = MaterialTheme.typography.bodySmall, color = colors.soft)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(
                            { onRetry(model) }, Modifier.heightIn(min = 48.dp).testTag("server-retry-model"), enabled = view.canRetry, shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.action.container, contentColor = colors.action.content)
                        ) { ServerButtonLabel(Icons.Filled.Replay, stringResource(R.string.common_retry)) }
                        OutlinedButton(
                            onPick, Modifier.heightIn(min = 48.dp).testTag("server-model"), enabled = view.canPick, shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, colors.line), colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.accent)
                        ) { ServerButtonLabel(Icons.Filled.SwapHoriz, stringResource(R.string.server_choose_another)) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun variantLabel(model: ServerModel): String = listOfNotNull(
    model.quantization ?: model.file.fileName,
    model.file.format.displayName.takeIf { model.quantization != null },
    model.file.sizeBytes.takeIf { it > 0 }?.let { Formatters.formatBytes(it, LocalContext.current.resources) },
).joinToString(" · ")

/** Who is being served and who waits. */
@Composable
internal fun QueueCard(route: ServerRouteSnapshot?) {
    val colors = LocalServerDetailColors.current
    val active = route?.active
    ServerSection(stringResource(R.string.server_queue_title), Modifier.testTag("server-queue")) {
        ServerDetailCard {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QueueTile(active?.let { stringResource(it.label) } ?: stringResource(R.string.server_queue_idle_now), stringResource(R.string.server_queue_now), active != null, Modifier.weight(1f))
                QueueTile("${route?.waiting ?: 0}", stringResource(R.string.server_queue_in_line), false, Modifier.weight(1f))
            }
            // The one in use is lit. The same words are read from the tile above.
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (source in ServerTurnSource.entries - ServerTurnSource.SWITCH) {
                    val on = source == active
                    Row(
                        Modifier.background(if (on) colors.live.container else Color.Transparent, CircleShape).padding(horizontal = 8.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(source.icon, null, Modifier.size(15.dp), tint = if (on) colors.live.content else colors.accent)
                        Text(stringResource(source.label), style = MaterialTheme.typography.labelMedium, color = if (on) colors.live.content else colors.soft)
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueTile(value: String, label: String, on: Boolean, modifier: Modifier) {
    val colors = LocalServerDetailColors.current
    Column(modifier.background(if (on) colors.live.container else MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 9.dp)
        .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
        val ink = if (on) colors.live.content else colors.ink
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ink, maxLines = 1)
        Text(label, style = MaterialTheme.typography.bodySmall, color = if (on) ink else colors.soft)
    }
}

internal val ServerTurnSource.label: Int
    get() = when (this) {
        ServerTurnSource.API -> R.string.server_guide_tab_api
        ServerTurnSource.CHAT -> R.string.nav_chat
        ServerTurnSource.VOICE -> R.string.server_source_voice
        ServerTurnSource.GAME -> R.string.games_title
        ServerTurnSource.IMAGE -> R.string.server_ability_images
        ServerTurnSource.SWITCH -> R.string.server_model
    }

private val ServerTurnSource.icon: ImageVector
    get() = when (this) {
        ServerTurnSource.API -> Icons.Filled.Code
        ServerTurnSource.CHAT -> Icons.AutoMirrored.Filled.Chat
        ServerTurnSource.VOICE -> Icons.Filled.Mic
        ServerTurnSource.GAME -> Icons.Filled.SportsEsports
        ServerTurnSource.IMAGE -> Icons.Filled.Image
        ServerTurnSource.SWITCH -> Icons.Filled.SwapHoriz
    }

/** Everything the server offers. What cannot be used yet is dimmed and says so. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AbilitiesCard(abilities: ServerAbilities) {
    val colors = LocalServerDetailColors.current
    val all = listOf(
        Triple(R.string.nav_chat, Icons.AutoMirrored.Filled.Chat, true),
        Triple(R.string.server_ability_photos, Icons.Filled.PhotoCamera, abilities.photos),
        Triple(R.string.server_ability_tools, Icons.Filled.Build, abilities.tools),
        Triple(R.string.server_ability_thinking, Icons.Filled.Psychology, abilities.thinking),
        Triple(R.string.server_ability_images, Icons.Filled.Image, abilities.images),
        Triple(R.string.server_ability_voices, Icons.Filled.RecordVoiceOver, abilities.voices),
        Triple(R.string.server_ability_search, Icons.Filled.Search, abilities.search)
    )
    ServerSection(stringResource(R.string.server_abilities)) {
        ServerDetailCard {
            FlowRow(Modifier.testTag("server-abilities"), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                for ((label, icon, ready) in all) {
                    val name = stringResource(label)
                    val state = stringResource(if (ready) R.string.server_ability_ready else R.string.server_ability_missing)
                    val pair = if (ready) colors.live else ServerColorPair(MaterialTheme.colorScheme.surfaceContainerHigh, colors.soft)
                    Row(
                        Modifier.background(pair.container, CircleShape).padding(start = 9.dp, end = 11.dp, top = 6.dp, bottom = 6.dp).clearAndSetSemantics { contentDescription = "$name, $state" },
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(icon, null, Modifier.size(16.dp), tint = pair.content)
                        Text(name, style = MaterialTheme.typography.labelLarge, color = pair.content)
                        Icon(if (ready) Icons.Filled.Check else Icons.Filled.Remove, null, Modifier.size(14.dp), tint = pair.content)
                    }
                }
            }
            if (!(abilities.photos && abilities.images && abilities.voices && abilities.search)) {
                Text(stringResource(R.string.server_abilities_hint), style = MaterialTheme.typography.bodySmall, color = colors.soft)
            }
        }
    }
}

@Composable
internal fun ServerGuideLink(running: Boolean, onClick: () -> Unit) = ServerRow(
    Icons.AutoMirrored.Filled.MenuBook, stringResource(R.string.server_guide_short_title),
    stringResource(if (running) R.string.server_guide_examples_hint else R.string.server_guide_first_client), Modifier.testTag("server-open-guide"), onClick
) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) }

/** Minutes in words, such as "1 h 30 min". */
@Composable
internal fun limitLabel(minutes: Int?): String = when {
    minutes == null -> stringResource(R.string.server_limit_none)
    minutes < 60 -> stringResource(R.string.server_minutes, minutes)
    minutes % 60 == 0 -> stringResource(R.string.server_hours, minutes / 60)
    else -> stringResource(R.string.server_hours_minutes, minutes / 60, minutes % 60)
}

/** How long the server may run. The same row works before the start and while it runs. */
@Composable
internal fun LimitRow(minutes: Int?, onLimit: (Int?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    ServerRow(Icons.Filled.Timer, stringResource(R.string.server_limit), limitLabel(minutes), Modifier.testTag("server-limit"), { open = true }) {
        Text(stringResource(R.string.server_motion_change), Modifier.padding(end = 4.dp), color = LocalServerDetailColors.current.accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
    if (open) LimitSheet(minutes, onDismiss = { open = false }) { open = false; onLimit(it) }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun LimitSheet(minutes: Int?, onDismiss: () -> Unit, onPick: (Int?) -> Unit) {
    val custom = minutes != null && minutes !in ServerLimit.CHOICES
    var picked by remember { mutableStateOf(minutes) }
    var own by remember { mutableStateOf(custom) }
    // Quarter hours up to a whole day.
    var quarters by remember { mutableFloatStateOf(((minutes ?: 120) / 15f).coerceIn(1f, ServerLimit.LONGEST / 15f)) }
    ModalBottomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.server_limit), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.server_limit_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (choice in ServerLimit.CHOICES) FilterChip(!own && picked == choice, { own = false; picked = choice }, { Text(limitLabel(choice)) }, Modifier.heightIn(min = 44.dp).testTag("server-limit-$choice"))
                FilterChip(own, { own = true; picked = (quarters.roundToInt() * 15) }, { Text(stringResource(R.string.server_limit_own)) }, Modifier.heightIn(min = 44.dp).testTag("server-limit-own"))
            }
            if (own) {
                val label = limitLabel(quarters.roundToInt() * 15)
                Text(label, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                Slider(quarters, { quarters = it; picked = it.roundToInt() * 15 }, Modifier.semantics { contentDescription = label }, valueRange = 1f..ServerLimit.LONGEST / 15f)
            }
            if (picked == null || picked!! > 180) Text(stringResource(R.string.server_limit_battery), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button({ onPick(picked) }, Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("server-limit-save")) { Text(stringResource(R.string.onboarding_done)) }
        }
    }
}

/** One way to reach the server, as a radio button with an explanation. */
@Composable
internal fun AccessRow(mode: ServerAccess, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    val colors = LocalServerDetailColors.current
    val body = stringResource(when (mode) {
        ServerAccess.PHONE -> R.string.server_phone_hint
        ServerAccess.WIFI -> R.string.server_wifi_reach
        ServerAccess.INTERNET -> R.string.server_internet_reach
    })
    Surface(
        Modifier.fillMaxWidth().selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect).testTag("server-access-" + mode.name).alpha(if (enabled) 1f else .6f),
        shape = RoundedCornerShape(16.dp), color = if (selected) colors.selected.container else colors.card, contentColor = if (selected) colors.selected.content else colors.ink,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) colors.accent else colors.line)
    ) {
        Row(Modifier.heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.RadioButton(selected, null, enabled = enabled)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(mode.label()), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(body, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
