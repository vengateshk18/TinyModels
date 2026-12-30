package com.ai.tinymodels.feature.chat

import androidx.compose.ui.graphics.graphicsLayer
import com.ai.tinymodels.core.ui.rememberDecorLoop
import com.ai.tinymodels.feature.settings.SettingsGearButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import com.ai.tinymodels.core.ui.feed.FeedAnimation
import com.ai.tinymodels.core.ui.feed.FeedMessage
import com.ai.tinymodels.core.ui.feed.FilterSortButton
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.ai.tinymodels.feature.chat.components.AnimatedVoiceModeWaveform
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
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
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
    var options by rememberSaveable(stateSaver = ChatListOptionsSaver) { mutableStateOf(ChatListOptions()) }
    var filtering by rememberSaveable { mutableStateOf(false) }
    var sorting by rememberSaveable { mutableStateOf(false) }
    val shown = remember(chats, options) { chats.arranged(options, System.currentTimeMillis()) }
    val rows = remember(shown) { chatListRows(shown) }
    val scope = rememberCoroutineScope()
    fun choose(new: ChatListOptions) {
        options = new
        scope.launch { listState.scrollToItem(0) }
    }
    var lastNewestChatId by remember { mutableStateOf<String?>(null) }
    val newestId = newestChatId(chats)

    // Returning from voice mode can create a conversation that was never on
    // screen. Follow the newest row, including when a pinned section pushes it
    // below the first viewport.
    LaunchedEffect(newestId) {
        // Another order or a filter is the reader's own choice, so the list stays where it is.
        if (!options.hasSort && !options.hasFilters && shouldScrollChatListToNewest(lastNewestChatId, newestId)) {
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
                actions = {
                    if (chats.isNotEmpty()) FilterSortButton(options.hasFilters, options.hasSort, onFilter = { filtering = true }, onSort = { sorting = true })
                    SettingsGearButton(onOpenSettings)
                },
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
        } else Column(Modifier.fillMaxSize().padding(padding)) {
            if (options.hasFilters) ChatFilterChips(options, ::choose)
            if (shown.isEmpty()) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.Center) {
                FeedMessage(FeedAnimation.EMPTY, stringResource(R.string.chat_filter_none_title), stringResource(R.string.chat_filter_none_message)) {
                    FilledTonalButton(onClick = { choose(options.withoutFilters()) }) { Text(stringResource(R.string.chat_filter_clear)) }
                }
            } else LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = 8.dp,
                    // Two stacked FABs: voice (56) + gap (12) + new chat (56)
                    // plus the Scaffold inset and breathing room.
                    bottom = 168.dp
                )
            ) {
                items(rows, key = { it.key }, contentType = { it::class }) { row ->
                    when (row) {
                        is ChatListRow.Header -> ListSectionLabel(
                            stringResource(
                                when {
                                    row.pinned -> R.string.chat_section_pinned
                                    options.hasSort -> R.string.chat_section_other
                                    else -> R.string.chat_section_recent
                                }
                            )
                        )
                        is ChatListRow.Chat -> ChatSessionRow(
                            chat = row.chat,
                            onClick = { onOpenChat(row.chat.id) },
                            onTogglePin = { viewModel.togglePin(row.chat) },
                            onRename = { renaming = row.chat },
                            onDelete = { pendingDelete = row.chat }
                        )
                        ChatListRow.Ad -> Box(Modifier.padding(horizontal = 16.dp)) {
                            NativeAdSlot(AdPlacement.ChatList, verticalSpacing = 12.dp)
                        }
                    }
                }
            }
        }
    }

    if (filtering) ChatFilterSheet(options, remember(chats) { chatModels(chats) }, onDismiss = { filtering = false }) { filtering = false; choose(it) }
    if (sorting) ChatSortSheet(options.sort, onDismiss = { sorting = false }) { sorting = false; choose(options.copy(sort = it)) }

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
    val pulse by rememberDecorLoop(1_400, reverse = true)

    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val secondary = MaterialTheme.colorScheme.secondary
    val onPrimary = MaterialTheme.colorScheme.onPrimary

    Surface(
        onClick = onClick,
        shape = CircleShape,
        shadowElevation = 8.dp,
        modifier = modifier.graphicsLayer {
            scaleX = .96f + .08f * pulse
            scaleY = scaleX
        }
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
            AnimatedVoiceModeWaveform(
                color = onPrimary,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(primary, tertiary)))
                    .semantics { contentDescription = label }
            )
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
