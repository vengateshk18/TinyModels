package com.ai.tinymodels.feature.chat.tools

import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.inference.skills.Skill
import com.ai.tinymodels.core.inference.skills.SkillBudget
import com.ai.tinymodels.core.inference.skills.SkillProblem
import com.ai.tinymodels.feature.chat.ChatViewModel
import com.ai.tinymodels.feature.chat.model.ChatEvent
import com.ai.tinymodels.feature.settings.SettingsDetailTopBar

/**
 * Choose which tools and skills this chat sends to the model. Changes apply to the
 * chat that opened the screen; skills imported here are available to every chat.
 */
@Composable
fun ChatToolsScreen(
    roomViewModel: ChatViewModel,
    onBack: () -> Unit,
    toolsViewModel: ChatToolsViewModel = hiltViewModel(),
) {
    val room by roomViewModel.uiState.collectAsStateWithLifecycle()
    val state = remember(room) { roomViewModel.toolsScreenState(room) }
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    var pendingDelete by remember { mutableStateOf<Skill?>(null) }

    LaunchedEffect(toolsViewModel) {
        toolsViewModel.events.collect { notice ->
            val message = when (notice) {
                is ChatToolsViewModel.Notice.Imported -> {
                    roomViewModel.onEvent(ChatEvent.SetSkill(notice.skill.id, true))
                    resources.getString(R.string.skills_imported, notice.skill.name)
                }
                is ChatToolsViewModel.Notice.Failed -> when (notice.problem) {
                    SkillProblem.NO_FRONTMATTER -> resources.getString(R.string.skills_error_header)
                    SkillProblem.NO_NAME -> resources.getString(R.string.skills_error_name)
                    SkillProblem.NO_DESCRIPTION -> resources.getString(R.string.skills_error_description)
                    SkillProblem.NO_INSTRUCTIONS -> resources.getString(R.string.skills_error_instructions)
                    SkillProblem.TOO_LONG -> resources.getString(
                        R.string.skills_error_too_long, notice.tokens ?: 0, SkillBudget.MAX_TOKENS_PER_SKILL
                    )
                    SkillProblem.FILE_TOO_LARGE -> resources.getString(R.string.skills_error_file)
                    SkillProblem.UNREADABLE -> resources.getString(R.string.skills_error_unreadable)
                }
            }
            snackbar.showSnackbar(message)
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(toolsViewModel::import)
    }

    Scaffold(
        topBar = { SettingsDetailTopBar(stringResource(R.string.tools_title), onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "intro") { IntroCard() }
            item(key = "budget") { BudgetCard(state) }
            item(key = "tools-heading") { SectionHeading(stringResource(R.string.tools_section_tools)) }
            items(state.tools, key = { "tool-" + it.name }) { row ->
                ToolCard(row) { enabled ->
                    roomViewModel.onEvent(
                        if (row.name == "web_search") ChatEvent.ToggleWebSearch(enabled)
                        else ChatEvent.SetTool(row.name, enabled)
                    )
                }
            }
            item(key = "skills-heading") { SectionHeading(stringResource(R.string.tools_section_skills)) }
            items(state.skills, key = { "skill-" + it.skill.id }) { row ->
                SkillCard(
                    row = row,
                    onToggle = { roomViewModel.onEvent(ChatEvent.SetSkill(row.skill.id, it)) },
                    onDelete = { pendingDelete = row.skill },
                )
            }
            item(key = "import") { ImportCard { importer.launch(arrayOf("*/*")) } }
            item(key = "ad") { NativeAdSlot(AdPlacement.Tools) }
        }
    }

    pendingDelete?.let { skill ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            icon = { Icon(Icons.Outlined.DeleteOutline, null) },
            title = { Text(stringResource(R.string.skills_delete_title)) },
            text = { Text(stringResource(R.string.skills_delete_body, skill.name)) },
            confirmButton = {
                TextButton(onClick = {
                    toolsViewModel.delete(skill.id)
                    pendingDelete = null
                }) { Text(stringResource(R.string.skills_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.skills_delete_cancel)) }
            },
        )
    }
}

@Composable
private fun IntroCard() {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.primaryContainer, contentColor = colors.onPrimaryContainer, shape = RoundedCornerShape(24.dp)) {
        Row(Modifier.padding(18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(colors.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Build, null, tint = colors.onPrimary)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.tools_intro), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.tools_models_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onPrimaryContainer.copy(alpha = 0.8f),
                )
            }
        }
    }
}

@Composable
private fun BudgetCard(state: ChatToolsScreenState) {
    val colors = MaterialTheme.colorScheme
    val share = if (state.contextTokens > 0) state.totalTokens.toFloat() / state.contextTokens else 0f
    val progress by animateFloatAsState(share.coerceIn(0f, 1f), label = "toolBudget")
    val barColor by animateColorAsState(if (state.heavy) colors.error else colors.primary, label = "toolBudgetColor")
    Surface(color = colors.surfaceContainerLow, shape = RoundedCornerShape(20.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp).animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                if (state.totalTokens == 0) stringResource(R.string.tools_cost_none)
                else stringResource(R.string.tools_cost, state.totalTokens),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                color = barColor,
                trackColor = colors.surfaceContainerHighest,
                drawStopIndicator = {},
            )
            AnimatedVisibility(state.heavy, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Notice(Icons.Outlined.WarningAmber, stringResource(R.string.tools_cost_heavy, state.contextTokens), colors.error)
            }
            AnimatedVisibility(state.busy, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Notice(Icons.Outlined.HourglassTop, stringResource(R.string.tools_busy), colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Notice(icon: ImageVector, text: String, tint: androidx.compose.ui.graphics.Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, Modifier.size(18.dp), tint = tint)
        Text(text, style = MaterialTheme.typography.bodySmall, color = tint)
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text,
        modifier = Modifier.padding(top = 14.dp, start = 4.dp, bottom = 2.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun ToolCard(row: ToolRow, onToggle: (Boolean) -> Unit) {
    val icon = when (row.name) {
        "web_search" -> Icons.Outlined.Public
        "calculator" -> Icons.Outlined.Calculate
        "device_snapshot" -> Icons.Outlined.PhoneAndroid
        else -> Icons.Outlined.Build
    }
    val body = when {
        row.turnedOffInSettings -> stringResource(R.string.tool_web_off)
        else -> ToolTexts.bodyRes(row.name)?.let { stringResource(it) }.orEmpty()
    }
    val chips = buildList {
        add(stringResource(if (row.needsInternet) R.string.tool_badge_internet else R.string.tool_badge_on_device))
        add(stringResource(R.string.tool_tokens, row.tokens))
        if (row.requiredBy.isNotEmpty()) add(stringResource(R.string.tool_required_by, row.requiredBy.joinToString()))
    }
    OptionCard(icon, toolTitle(row.name), body, chips, row.checked, row.enabled, onToggle)
}

@Composable
private fun SkillCard(row: SkillRow, onToggle: (Boolean) -> Unit, onDelete: () -> Unit) {
    val chips = buildList {
        add(stringResource(if (row.skill.builtIn) R.string.skill_badge_builtin else R.string.skill_badge_imported))
        add(stringResource(R.string.tool_tokens, row.tokens))
        if (row.toolNames.isNotEmpty()) {
            add(stringResource(R.string.skill_uses, row.toolNames.map { toolTitle(it) }.distinct().joinToString()))
        }
    }
    val title = skillTitle(row.skill)
    OptionCard(
        icon = Icons.Outlined.AutoAwesome,
        title = title,
        body = skillBody(row.skill),
        chips = chips,
        checked = row.checked,
        enabled = row.enabled,
        onToggle = onToggle,
        trailing = if (row.skill.builtIn) null else {
            {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.skills_delete, title))
                }
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OptionCard(
    icon: ImageVector,
    title: String,
    body: String,
    chips: List<String>,
    checked: Boolean,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (checked) colors.secondaryContainer else colors.surfaceContainerLow, label = "optionContainer"
    )
    val badge by animateColorAsState(if (checked) colors.primary else colors.surfaceContainerHighest, label = "optionBadge")
    val badgeIcon by animateColorAsState(if (checked) colors.onPrimary else colors.onSurfaceVariant, label = "optionIcon")
    Surface(color = container, shape = RoundedCornerShape(20.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onToggle)
                .padding(start = 14.dp, end = 10.dp, top = 14.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(badge), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(22.dp), tint = badgeIcon)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (body.isNotEmpty()) {
                    Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                FlowRow(
                    Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    chips.forEach { Chip(it) }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Switch(checked = checked, onCheckedChange = null, enabled = enabled)
                trailing?.invoke()
            }
        }
    }
}

@Composable
private fun Chip(text: String) {
    Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), shape = RoundedCornerShape(8.dp)) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ImportCard(onImport: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainerLow, shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(R.string.skills_import_hint, SkillBudget.MAX_TOKENS_PER_SKILL),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            OutlinedButton(onClick = onImport, modifier = Modifier.widthIn(min = 200.dp)) {
                Icon(Icons.Outlined.UploadFile, null, Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.skills_import))
            }
        }
    }
}
