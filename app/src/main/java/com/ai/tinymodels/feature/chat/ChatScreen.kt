package com.ai.tinymodels.feature.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.feature.chat.components.ChatHistoryDrawer
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.server.serverAwareModelPicker
import com.ai.tinymodels.feature.chat.components.ChatInputBar
import com.ai.tinymodels.feature.chat.components.EditMessageDialog
import com.ai.tinymodels.feature.chat.components.InferenceSettingsSheet
import com.ai.tinymodels.feature.chat.components.ChatContentWidth
import com.ai.tinymodels.feature.chat.components.MessageBubble
import com.ai.tinymodels.feature.chat.components.ModelChip
import com.ai.tinymodels.feature.chat.components.ModelLoadingDialog
import com.ai.tinymodels.feature.chat.components.ModelPickerSheet
import com.ai.tinymodels.feature.chat.model.ChatEvent
import com.ai.tinymodels.feature.chat.model.ChatUiState
import com.ai.tinymodels.feature.chat.model.GenerationState
import com.ai.tinymodels.feature.chat.model.HeaderPhase
import com.ai.tinymodels.feature.chat.model.ModelChipState
import com.ai.tinymodels.feature.chat.model.headerPhase
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Top-level chat destination. Wires the MVI ViewModel to stateless components. */
@Composable
fun ChatScreen(
    onNavigateToModels: () -> Unit,
    onNavigateToSettings: () -> Unit,
    viewModel: ChatViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val downloadedModels by viewModel.downloadedModels.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(viewModel) {
        viewModel.reviewRequest.collect {
            (context as? android.app.Activity)?.let { activity ->
                viewModel.requestInAppReview(activity)
            }
        }
    }

    ChatScreenContent(
        uiState = uiState,
        downloadedModels = downloadedModels,
        onEvent = viewModel::onEvent,
        onSubmit = { text, uri, accepted -> viewModel.sendFromComposer(text, uri?.toString(), accepted) },
        onNavigateToModels = onNavigateToModels,
        onNavigateToSettings = onNavigateToSettings
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatScreenContent(
    uiState: ChatUiState,
    downloadedModels: List<com.ai.tinymodels.domain.model.DownloadedModel>,
    onEvent: (ChatEvent) -> Unit,
    onSubmit: (String, android.net.Uri?, () -> Unit) -> Unit,
    onNavigateToModels: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
        val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showModelPicker by remember { mutableStateOf(false) }
    val chooseModel = serverAwareModelPicker(uiState.serverControlsModel) { showModelPicker = true }
    var editingMessage by remember { mutableStateOf<Pair<String, String>?>(null) }

    // Surface transient errors as snackbars.
    LaunchedEffect(uiState.error) {
        uiState.error?.let {
            snackbarHostState.showSnackbar(it.message, actionLabel = it.actionLabel)
            onEvent(ChatEvent.DismissError)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ChatHistoryDrawer(
                chats = uiState.chats,
                activeChatId = uiState.activeChatId,
                onOpenChat = {
                    onEvent(ChatEvent.OpenChat(it))
                    scope.launch { drawerState.close() }
                },
                onNewChat = {
                    onEvent(ChatEvent.NewChat)
                    scope.launch { drawerState.close() }
                },
                onDeleteChat = { onEvent(ChatEvent.DeleteChat(it)) }
            )
        }
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        ModelChip(
                            state = uiState.model,
                            onClick = chooseModel
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Filled.Menu, contentDescription = stringResource(R.string.chat_open_chats_content_description))
                        }
                    },
                    actions = {
                        // Inference settings — only available when a model is ready.
                        if (uiState.model is ModelChipState.Ready) {
                            IconButton(onClick = { onEvent(ChatEvent.OpenInferenceSettings) }) {
                                Icon(Icons.Filled.Tune, contentDescription = stringResource(R.string.chat_room_session_settings_content_description))
                            }
                        }
                        IconButton(onClick = onNavigateToSettings) {
                            Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.chat_settings_content_description))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    when {
                        !uiState.hasDownloadedModels ->
                            EmptyState(
                                title = stringResource(R.string.chat_no_models_title),
                                body = stringResource(R.string.chat_no_models_body),
                                actionLabel = stringResource(R.string.chat_browse_models),
                                onAction = onNavigateToModels
                            )
                        !uiState.serverControlsModel && uiState.model is ModelChipState.NotSelected ->
                            EmptyState(
                                title = stringResource(R.string.chat_pick_model_title),
                                body = stringResource(R.string.chat_choose_downloaded_model_body),
                                actionLabel = stringResource(R.string.chat_room_choose),
                                onAction = chooseModel
                            )
                        uiState.messages.isEmpty() ->
                            EmptyState(
                                title = stringResource(R.string.chat_room_say_hello_title),
                                body = stringResource(R.string.chat_room_say_hello_body)
                            )
                        else -> MessageList(
                            uiState,
                            onEvent,
                            onEditMessage = { id, text -> editingMessage = id to text }
                        )
                    }
                }

                if (headerPhase(uiState, searching = false) == HeaderPhase.QUEUED) {
                    Text(
                        text = stringResource(R.string.chat_server_queued),
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                ChatInputBar(
                    generation = uiState.generation,
                    canSend = uiState.canSend,
                    onSend = { _, _ -> },
                    onSubmit = onSubmit,
                    onStop = { onEvent(ChatEvent.CancelGeneration) }
                )
            }
        }
    }

    LaunchedEffect(uiState.serverControlsModel) { if (uiState.serverControlsModel) showModelPicker = false }
    if (showModelPicker && !uiState.serverControlsModel) {
        ModelPickerSheet(
            models = downloadedModels,
            activeModelId = (uiState.model as? ModelChipState.Ready)?.modelId,
            onSelect = {
                onEvent(ChatEvent.SelectModel(it))
                showModelPicker = false
            },
            onDismiss = { showModelPicker = false }
        )
    }

    // Non-dismissible loading dialog — removed by ViewModel when engine is ready.
    uiState.modelLoadProgress?.let { progress ->
        ModelLoadingDialog(progress = progress)
    }

    editingMessage?.let { (messageId, originalText) ->
        EditMessageDialog(
            originalText = originalText,
            laterMessages = uiState.messagesAfter(messageId) ?: return@let,
            onConfirm = { newText, removalIds ->
                onEvent(ChatEvent.EditMessage(messageId, newText, removalIds))
                editingMessage = null
            },
            onDismiss = { editingMessage = null }
        )
    }

    // Inference settings sheet
    if (uiState.showInferenceSettings) {
        InferenceSettingsSheet(
            current = uiState.inferenceSettings,
            defaultThinkingMode = uiState.defaultThinkingMode,
            showThinking = uiState.showThinking,
            onSave = { settings ->
                onEvent(ChatEvent.UpdateInferenceSettings(settings))
                onEvent(ChatEvent.CloseInferenceSettings)
            },
            onDismiss = { onEvent(ChatEvent.CloseInferenceSettings) }
        )
    }
}

@Composable
private fun MessageList(
    uiState: ChatUiState,
    onEvent: (ChatEvent) -> Unit,
    onEditMessage: (String, String) -> Unit
) {
    val listState = rememberLazyListState()
    // Auto-scroll to the latest message when the list grows or the last item updates.
    LaunchedEffect(
        uiState.messages.size,
        uiState.messages.lastOrNull()?.text?.length,
        uiState.messages.lastOrNull()?.isStreaming
    ) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    // The reply text is revealed by a typewriter, so the bubble grows between
    // native callbacks. Follow the bottom while it streams, unless the user
    // deliberately scrolls away to read earlier messages.
    var followStreaming by remember { mutableStateOf(true) }
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(isDragged) {
        if (isDragged) followStreaming = false
    }
    val latestStreaming by rememberUpdatedState(
        uiState.messages.lastOrNull()?.isStreaming == true
    )
    val latestMessageCount by rememberUpdatedState(uiState.messages.size)
    LaunchedEffect(Unit) {
        while (true) {
            if (latestStreaming && followStreaming && latestMessageCount > 0) {
                listState.scrollToItem(latestMessageCount - 1)
            }
            // Re-arm following once the user is back at the bottom.
            if (!listState.canScrollForward && !isDragged) {
                followStreaming = true
            }
            delay(100)
        }
    }
    ChatContentWidth { listModifier ->
        LazyColumn(
            state = listState,
            modifier = listModifier,
            // Extra bottom spacing so the last bubble isn't hidden behind the input bar.
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 80.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(uiState.messages, key = { _, message -> message.id }) { index, message ->
                MessageBubble(
                    message = message,
                    onRegenerate = if (uiState.canRegenerate(message.id)) {
                        { onEvent(ChatEvent.Regenerate(message.id)) }
                    } else null,
                    onEdit = if (message.isUser && uiState.canSend) {
                        { text -> onEditMessage(message.id, text) }
                    } else null,
                    showThinking = uiState.showThinking,
                    activePhase = if (message.isStreaming) uiState.replyTimeline?.activePhase else null,
                    listState = listState,
                    itemIndex = index
                )
            }
        }
    }
}

@Composable
private fun EmptyState(
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
            if (actionLabel != null && onAction != null) {
                androidx.compose.material3.TextButton(
                    onClick = onAction,
                    modifier = Modifier.padding(top = 12.dp)
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}
