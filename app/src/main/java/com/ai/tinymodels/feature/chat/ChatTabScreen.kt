package com.ai.tinymodels.feature.chat

import com.ai.tinymodels.feature.settings.SettingsGearButton
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.ai.tinymodels.feature.chat.voice.VoiceModePolicy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.components.EmptyState
import com.ai.tinymodels.feature.chat.model.ChatListItem

/**
 * Chat tab: shows the list of chat sessions + a FAB to create a new one.
 * Tapping a session navigates to [ChatRoomScreen] (N3).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatTabScreen(
    onOpenChat: (String) -> Unit,
    onNavigateToModels: () -> Unit,
    onNavigateToVoiceMode: () -> Unit,
    onOpenSettings: () -> Unit = {},
    viewModel: ChatListViewModel = hiltViewModel()
) {
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showSnackbar by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<ChatListItem?>(null) }
    var renaming by remember { mutableStateOf<ChatListItem?>(null) }
    val listState = rememberLazyListState()
    var lastNewestChatId by remember { mutableStateOf<String?>(null) }
    val newestId = newestChatId(chats)

    // Returning from voice mode can create a conversation that was never on
    // screen. Follow the newest row, including when a pinned section pushes it
    // below the first viewport.
    LaunchedEffect(newestId) {
        if (shouldScrollChatListToNewest(lastNewestChatId, newestId)) {
            newestChatScrollIndex(chats)?.let { listState.scrollToItem(it) }
        }
        lastNewestChatId = newestId
    }

    LaunchedEffect(showSnackbar) {
        showSnackbar?.let {
            snackbarHostState.showSnackbar(it)
            showSnackbar = null
        }
    }

    val safeTopHorizontal = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

    Scaffold(
        contentWindowInsets = safeTopHorizontal,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.chat_tab_title)) },
                actions = { SettingsGearButton(onOpenSettings) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            )
        },
        floatingActionButton = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.End
            ) {
                // Point 2: Unique AI customized animated FAB for voice mode
                AiVoiceFab(onClick = onNavigateToVoiceMode)

                FloatingActionButton(
                    onClick = {
                        viewModel.createNewChat(
                            onCreated = { chatId -> onOpenChat(chatId) },
                            onError = { msg -> showSnackbar = msg }
                        )
                    }
                ) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.chat_new_chat))
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        if (chats.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                EmptyState(
                    title = stringResource(R.string.chat_no_conversations),
                    message = stringResource(R.string.chat_tap_plus_to_start)
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(
                    top = 8.dp,
                    // Two stacked FABs: voice (56) + gap (12) + new chat (56)
                    // plus the Scaffold inset and breathing room.
                    bottom = 168.dp
                )
            ) {
                val pinned = chats.filter { it.isPinned }
                val unpinned = chats.filterNot { it.isPinned }

                if (pinned.isNotEmpty()) {
                    item(key = "header-pinned") { ListSectionLabel(stringResource(R.string.chat_section_pinned)) }
                    items(pinned, key = { it.id }) { chat ->
                        ChatSessionRow(
                            chat = chat,
                            onClick = { onOpenChat(chat.id) },
                            onTogglePin = { viewModel.togglePin(chat) },
                            onRename = { renaming = chat },
                            onDelete = { pendingDelete = chat }
                        )
                    }
                }
                if (unpinned.isNotEmpty()) {
                    if (pinned.isNotEmpty()) {
                        item(key = "header-recent") { ListSectionLabel(stringResource(R.string.chat_section_recent)) }
                    }
                    items(unpinned, key = { it.id }) { chat ->
                        ChatSessionRow(
                            chat = chat,
                            onClick = { onOpenChat(chat.id) },
                            onTogglePin = { viewModel.togglePin(chat) },
                            onRename = { renaming = chat },
                            onDelete = { pendingDelete = chat }
                        )
                    }
                }
            }
        }
    }

    // Delete confirmation dialog
    pendingDelete?.let { chat ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.chat_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.chat_delete_body,
                        chat.title.ifBlank { stringResource(R.string.chat_untitled) }
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteChat(chat.id)
                    pendingDelete = null
                }) { Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }

    // Rename dialog
    renaming?.let { chat ->
        RenameChatDialog(
            chat = chat,
            onDismiss = { renaming = null },
            onConfirm = { newTitle ->
                viewModel.renameChat(chat.id, newTitle)
                renaming = null
            }
        )
    }
}

/**
 * Point 2: Unique AI customized animated FAB.
 */
@Composable
private fun AiVoiceFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "aiFab")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "aiFabPulse"
    )

    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "aiFabWave"
    )
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val secondary = MaterialTheme.colorScheme.secondary
    val onPrimary = MaterialTheme.colorScheme.onPrimary

    Surface(
        onClick = onClick,
        shape = CircleShape,
        shadowElevation = 8.dp,
        modifier = modifier.scale(pulse)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .background(
                    Brush.sweepGradient(
                        colors = listOf(primary, tertiary, secondary, primary)
                    )
                )
                .padding(3.dp),
            contentAlignment = Alignment.Center
        ) {
            // A voice waveform, not a sparkle: it says "talk" and is not
            // mistaken for another assistant's logo.
            val label = stringResource(R.string.voice_mode_open)
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(primary, tertiary)))
                    .semantics { contentDescription = label }
            ) {
                val bars = 5
                val barWidth = size.width * 0.07f
                val gap = size.width * 0.075f
                val total = bars * barWidth + (bars - 1) * gap
                val startX = (size.width - total) / 2f
                val maxHeight = size.height * 0.46f
                repeat(bars) { index ->
                    val fraction = VoiceModePolicy.waveBarFraction(index, bars, phase, amplitude = 0.95f)
                    val height = maxHeight * fraction
                    drawRoundRect(
                        color = onPrimary,
                        topLeft = Offset(
                            startX + index * (barWidth + gap),
                            (size.height - height) / 2f
                        ),
                        size = Size(barWidth, height),
                        cornerRadius = CornerRadius(barWidth / 2f)
                    )
                }
            }
        }
    }
}

internal fun renameSelection(title: String): TextRange = TextRange(0, title.length)

@Composable
private fun ListSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 6.dp)
    )
}

@Composable
private fun RenameChatDialog(
    chat: ChatListItem,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember(chat.id) {
        mutableStateOf(
            TextFieldValue(
                text = chat.title,
                selection = renameSelection(chat.title)
            )
        )
    }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(chat.id) { focusRequester.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.chat_rename_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { new ->
                    text = if (new.text.length <= MAX_CHAT_TITLE_LENGTH) {
                        new
                    } else {
                        new.copy(
                            text = new.text.take(MAX_CHAT_TITLE_LENGTH),
                            selection = TextRange(MAX_CHAT_TITLE_LENGTH)
                        )
                    }
                },
                label = { Text(stringResource(R.string.chat_rename_label)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                supportingText = {
                    Text("${text.text.length}/$MAX_CHAT_TITLE_LENGTH")
                }
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.text) },
                enabled = text.text.isNotBlank()
            ) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

@Composable
private fun ChatSessionRow(
    chat: ChatListItem,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (chat.isPinned) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        tonalElevation = 1.dp,
        shadowElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.ChatBubbleOutline,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (chat.isPinned) {
                        Icon(
                            Icons.Filled.PushPin,
                            contentDescription = stringResource(R.string.chat_pinned_content_description),
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = chat.title.ifBlank { stringResource(R.string.chat_untitled) },
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                chat.preview?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 6.dp)
                ) {
                    Text(
                        text = Formatters.formatRelativeTime(
                            chat.updatedAt,
                            LocalContext.current.resources
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (chat.messageCount > 0) {
                        Text(
                            text = pluralStringResource(
                                R.plurals.chat_message_count,
                                chat.messageCount,
                                chat.messageCount
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    chat.modelDisplayName?.let { modelName ->
                        Icon(
                            Icons.Filled.Memory,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = modelName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.chat_options_content_description),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false }
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (chat.isPinned) R.string.chat_unpin else R.string.chat_pin
                                )
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Filled.PushPin, contentDescription = null)
                        },
                        onClick = {
                            menuOpen = false
                            onTogglePin()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chat_rename)) },
                        leadingIcon = {
                            Icon(Icons.Filled.Edit, contentDescription = null)
                        },
                        onClick = {
                            menuOpen = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.common_delete),
                                color = MaterialTheme.colorScheme.error
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}
