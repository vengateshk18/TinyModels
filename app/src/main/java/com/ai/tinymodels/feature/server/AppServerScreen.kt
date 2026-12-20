package com.ai.tinymodels.feature.server

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.FillableData
import androidx.compose.ui.autofill.createFromText
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.fillableData
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.inputText
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ads.rememberServerStartAd
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.feature.chat.components.ModelFilePickerSheet
import com.ai.tinymodels.feature.server.relay.isValidRelayUrl
import kotlinx.coroutines.launch

@Composable
internal fun AppServerScreen(
    onBack: () -> Unit,
    onBrowseModels: () -> Unit,
    preferredPath: String? = null,
    allowStartAd: Boolean = true,
    viewModel: ServerModelsViewModel = hiltViewModel(),
    onOpenGuide: () -> Unit = {},
    openClientSetupRequest: Boolean = false,
    onClientSetupOpened: () -> Unit = {},
) {
    val models by viewModel.models.collectAsStateWithLifecycle()
    val state by AppServerController.state.collectAsStateWithLifecycle()
    val route by ServerDispatch.state.collectAsStateWithLifecycle()
    val startupModel by AppServerController.startupModel.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var denied by rememberSaveable { mutableStateOf(false) }
    // Retain a pending start in memory only. Never restore a credential or start
    // a public session from saved state after process death.
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val showStartAd = rememberServerStartAd(
        eligible = allowStartAd && pending == null && !models.isNullOrEmpty() &&
            (state == ServerState.Idle || state is ServerState.Failed)
    )
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val start = pending
        pending = null
        start?.invoke()
    }
    ServerPanel(
        models = models,
        preferredPath = preferredPath,
        state = state,
        route = route,
        onSwitch = ServerDispatch::switch,
        startupModel = startupModel,
        onOpenGuide = onOpenGuide,
        openClientSetupRequest = openClientSetupRequest,
        onClientSetupOpened = onClientSetupOpened,
        waiting = pending != null,
        wifiDenied = denied,
        onBack = onBack,
        onBrowseModels = onBrowseModels,
        onStop = { AppServerController.stop(context) },
        onStart = { model, access, relay ->
            denied = false
            val permissions = buildList {
                if (access == ServerAccess.WIFI && Build.VERSION.SDK_INT >= 37) {
                    add(Manifest.permission.ACCESS_LOCAL_NETWORK)
                }
                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            }.filterNot { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
            val start: () -> Boolean = {
                // The permission result map can be empty on cancellation. Check the live
                // grant before opening a listener, without requiring notifications.
                val granted = Build.VERSION.SDK_INT >= 37 && access == ServerAccess.WIFI &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_LOCAL_NETWORK) ==
                    PackageManager.PERMISSION_GRANTED
                denied = !allowedToShare(access, Build.VERSION.SDK_INT, granted)
                !denied && AppServerController.start(context, model, access, relay)
            }
            if (permissions.isEmpty()) {
                // A ready ad can show during the tap that leaves setup. Permission
                // results and service callbacks never present fullscreen content.
                if (start()) showStartAd()
            } else {
                pending = { start() }
                permissionLauncher.launch(permissions.toTypedArray())
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ServerPanel(
    models: List<ServerModel>?,
    preferredPath: String? = null,
    state: ServerState,
    waiting: Boolean,
    wifiDenied: Boolean,
    onBack: () -> Unit,
    onBrowseModels: () -> Unit,
    onStop: () -> Unit,
    onStart: (ServerModel, ServerAccess, String?) -> Unit,
    route: ServerRouteSnapshot? = null,
    onSwitch: suspend (ServerModel) -> ServerSwitchOutcome = { ServerSwitchOutcome.Unavailable },
    startupModel: ServerModel? = null,
    onOpenGuide: () -> Unit = {},
    openClientSetupRequest: Boolean = false,
    onClientSetupOpened: () -> Unit = {},
    internetEnabled: Boolean = SERVER_INTERNET_ENABLED,
) {
    var choice by rememberSaveable(preferredPath) { mutableStateOf(preferredPath) }
    var pickedAccess by rememberSaveable { mutableStateOf(ServerAccess.PHONE) }
    val access = pickedAccess.releasedAccess(internetEnabled)
    // Deliberately do not use rememberTextFieldState: it saves the private setup URL.
    val relay = remember { TextFieldState() }
    var pickerOpen by remember { mutableStateOf(false) }
    val selected = selectedServerModel(models.orEmpty(), choice)
    val validRelay = remember(relay.text) { isValidRelayUrl(relay.text.toString()) }
    val sharing = state.ownsRuntime
    val running = state as? ServerState.Running
    val busy = sharing && running == null
    val presentation = serverDetailModel(state, route, models, selected, startupModel)
    val snackbar = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()
    val busyMessage = stringResource(R.string.server_switch_busy)
    val unavailableMessage = stringResource(R.string.server_switch_unavailable)
    val switchModel: (ServerModel) -> Unit = { model ->
        uiScope.launch {
            when (onSwitch(model)) {
                ServerSwitchOutcome.Busy -> snackbar.showSnackbar(busyMessage)
                ServerSwitchOutcome.Unavailable -> if (running != null) snackbar.showSnackbar(unavailableMessage)
                ServerSwitchOutcome.Success, ServerSwitchOutcome.AlreadyActive,
                is ServerSwitchOutcome.LoadFailed -> Unit // Model/transition is authoritative.
            }
        }
    }
    LaunchedEffect(busy) {
        if (busy) pickerOpen = false
    }
    val canStart = !waiting && selected != null && (access != ServerAccess.INTERNET || validRelay)
    val colors = serverDetailColors(MaterialTheme.colorScheme)
    val scroll = rememberScrollState()
    var lastSharing by rememberSaveable { mutableStateOf(sharing) }
    var wentLive by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(sharing) {
        if (lastSharing != sharing) {
            lastSharing = sharing
            scroll.scrollTo(0)
        }
    }
    LaunchedEffect(running != null) { if (running != null) wentLive = true }
    LaunchedEffect(openClientSetupRequest, running != null) {
        if (openClientSetupRequest && running == null) onClientSetupOpened()
    }
    val accessDenied = wifiDenied && access == ServerAccess.WIFI
    val motion = serverMotionPresentation(state, presentation.phase, wentLive, accessDenied)
    val failure = state as? ServerState.Failed
    val startupError = when {
        accessDenied -> stringResource(R.string.server_no_permission)
        failure?.reason == ServerFailure.MODEL_UNAVAILABLE && failure.model != null ->
            stringResource(R.string.server_switch_failed, failure.model.name)
        failure != null -> stringResource(when (failure.reason) {
            ServerFailure.NO_WIFI -> R.string.server_no_wifi
            ServerFailure.RELAY_FAILED -> R.string.server_relay_failed
            ServerFailure.MODEL_BUSY -> R.string.server_model_busy
            ServerFailure.MODEL_UNAVAILABLE -> R.string.server_model_unavailable
            ServerFailure.START_FAILED -> R.string.server_start_failed
        })
        else -> null
    }
    val inspection = LocalInspectionMode.current

    CompositionLocalProvider(LocalServerDetailColors provides colors) {
        Scaffold(
            containerColor = colors.page,
            contentColor = colors.ink,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = colors.page, navigationIconContentColor = colors.ink,
                            titleContentColor = colors.ink,
                        ),
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                            }
                        },
                        title = { Text(stringResource(R.string.server_title), fontWeight = FontWeight.Bold) },
                    )
                    HorizontalDivider(color = colors.line)
                }
            },
            bottomBar = {
                if (motion.action != ServerFooterAction.NONE) {
                    Column(Modifier.fillMaxWidth().background(colors.page)) {
                        HorizontalDivider(color = colors.line)
                        Box(
                            Modifier.fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(
                                    WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                                ))
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            val label = stringResource(when (motion.action) {
                                ServerFooterAction.NONE -> R.string.server_start
                                ServerFooterAction.BROWSE -> R.string.chat_browse_models
                                ServerFooterAction.START -> if (access == ServerAccess.INTERNET)
                                    R.string.server_create_link else R.string.server_start
                                ServerFooterAction.RETRY -> R.string.server_motion_try_again
                                ServerFooterAction.STOP -> R.string.server_motion_stop
                                ServerFooterAction.STOPPING -> R.string.server_stopping
                            })
                            val actionIcon = when (motion.action) {
                                ServerFooterAction.BROWSE -> Icons.Filled.AddCircleOutline
                                ServerFooterAction.RETRY -> Icons.Filled.Replay
                                ServerFooterAction.STOP, ServerFooterAction.STOPPING -> Icons.Filled.Stop
                                ServerFooterAction.START -> if (access == ServerAccess.INTERNET) Icons.Filled.Link else Icons.Filled.PlayArrow
                                ServerFooterAction.NONE -> Icons.Filled.PlayArrow
                            }
                            val actionTag = when (motion.action) {
                                ServerFooterAction.STOP, ServerFooterAction.STOPPING -> "server-stop"
                                ServerFooterAction.BROWSE -> "server-browse"
                                else -> "server-start"
                            }
                            val button = Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(min = 48.dp).testTag(actionTag)
                            if (motion.action == ServerFooterAction.STOP) {
                                OutlinedButton(
                                    onClick = onStop, modifier = button,
                                    shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, colors.line),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.card, contentColor = colors.accent),
                                ) { ServerButtonLabel(actionIcon, label) }
                            } else {
                                Button(
                                    modifier = button,
                                    enabled = when (motion.action) {
                                        ServerFooterAction.START, ServerFooterAction.RETRY -> canStart
                                        ServerFooterAction.BROWSE -> true
                                        else -> false
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.action.container, contentColor = colors.action.content),
                                    onClick = {
                                        if (motion.action == ServerFooterAction.BROWSE) onBrowseModels()
                                        else if (selected != null && canStart) {
                                            onStart(selected, access, relay.text.toString().trim().takeIf { access == ServerAccess.INTERNET })
                                            relay.clearText()
                                        }
                                    },
                                ) { ServerButtonLabel(actionIcon, label) }
                            }
                        }
                    }
                }
            },
        ) { insets ->
            BoxWithConstraints(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
                val wide = useWideServerDetail(maxWidth.value, LocalDensity.current.fontScale)
                val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                val modelCard: @Composable () -> Unit = {
                    if (motion.model) ModelCard(
                        presentation, showProgress = motion.progress == ServerProgress.MODEL,
                        onPick = { pickerOpen = true }, onRetry = switchModel,
                    )
                }
                val accessCard: @Composable () -> Unit = {
                    if (motion.access) {
                        AccessPicker(access, relay, validRelay, enabled = !waiting, internetEnabled = internetEnabled) {
                            pickedAccess = it
                            relay.clearText()
                        }
                    }
                }
                val connectionCard: @Composable () -> Unit = {
                    if (motion.connection && running != null) {
                        ServerAddress(running) { QueueSummary(route) }
                        ClientSetup(
                            running,
                            openRequest = openClientSetupRequest,
                            onOpened = onClientSetupOpened,
                        )
                    }
                }
                Column(
                    Modifier.widthIn(max = if (wide) 1100.dp else 600.dp)
                        .fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag(if (wide) "server-layout-wide" else "server-layout-compact"),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ServerMotionHero(
                        motion.hero, presentation.model, running, startupError,
                        showProgress = motion.progress == ServerProgress.STATUS,
                    )
                    if (wide && motion.model && (motion.access || motion.connection)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                modelCard()
                                if (motion.connection) ServerGuideLink(onOpenGuide)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                accessCard()
                                connectionCard()
                                if (motion.access) ServerGuideLink(onOpenGuide)
                            }
                        }
                    } else {
                        modelCard()
                        accessCard()
                        connectionCard()
                        ServerGuideLink(onOpenGuide)
                    }
                    // Preview the real no-fill layout without ever asking the ad SDK.
                    if (!inspection) {
                        NativeAdSlot(
                            AdPlacement.ServerDetail,
                            eligible = !busy && !waiting && !pickerOpen && !keyboardOpen &&
                                (running != null || !models.isNullOrEmpty()),
                            verticalSpacing = 24.dp,
                        )
                    }
                }
            }
        }
    }
    val pickerFiles = models.orEmpty()
    // If an API call arrives while the picker is already open, let the tap
    // receive the queue's atomic Busy result instead of silently discarding it.
    if (pickerOpen && (!sharing || running != null) && !busy && pickerFiles.isNotEmpty()) {
        val picked = if (sharing) route?.model else selected
        ModelFilePickerSheet(
            files = pickerFiles.map { it.file },
            activeModelId = picked?.file?.modelId,
            activeFileName = picked?.file?.fileName,
            onSelect = { modelId, fileName ->
                if (pickerOpen) {
                    pickerOpen = false
                    pickerFiles.firstOrNull { it.file.modelId == modelId && it.file.fileName == fileName }?.let {
                        if (sharing) switchModel(it) else choice = it.path
                    }
                }
            },
            onDismiss = { pickerOpen = false },
            rowLabel = { file ->
                val model = pickerFiles.first { it.file.modelId == file.modelId && it.file.fileName == file.fileName }
                model.name to variantLabel(model)
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelCard(
    view: ServerDetailModel,
    showProgress: Boolean,
    onPick: () -> Unit,
    onRetry: (ServerModel) -> Unit,
) {
    val colors = LocalServerDetailColors.current
    val model = view.model
    val failed = view.phase == ServerDetailModelPhase.LOAD_FAILED && model != null
    val title = when (view.phase) {
        ServerDetailModelPhase.SWITCHING -> stringResource(R.string.server_switching_named, requireNotNull(model).name)
        ServerDetailModelPhase.LOAD_FAILED -> stringResource(R.string.server_motion_load_failed, requireNotNull(model).name)
        ServerDetailModelPhase.NO_ACTIVE -> stringResource(R.string.server_no_active_model)
        else -> model?.name ?: stringResource(R.string.server_model_pick)
    }
    val showChange = view.canPick || when (view.phase) {
        ServerDetailModelPhase.SETUP, ServerDetailModelPhase.READY,
        ServerDetailModelPhase.SWITCHING, ServerDetailModelPhase.LOAD_FAILED -> true
        else -> false
    }
    ServerDetailCard {
        ServerCardLabel(stringResource(R.string.server_model))
        Box(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
            ServerStateTitle(title) { text ->
                Text(
                    text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    color = if (failed) colors.error else colors.ink,
                )
            }
        }
        if (model != null) {
            Text(
                variantLabel(model), Modifier.testTag("server-model-details"),
                style = MaterialTheme.typography.bodyMedium, color = colors.soft,
            )
        }
        if (failed) {
            Text(stringResource(R.string.server_motion_recovery_hint), style = MaterialTheme.typography.bodyMedium,
                color = colors.soft, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        if (showProgress) ServerMotionMeter(title, Modifier.padding(top = 3.dp).testTag("server-model-progress"))
        if (showChange) {
            HorizontalDivider(color = colors.line)
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                OutlinedButton(
                    onClick = onPick, enabled = view.canPick,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("server-model"),
                    shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, colors.line),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.accent),
                ) {
                    ServerButtonLabel(Icons.Filled.SwapHoriz, stringResource(when {
                        failed -> R.string.server_choose_another
                        model == null -> R.string.server_model_pick
                        else -> R.string.server_motion_change
                    }))
                }
                if (failed) {
                    Button(
                        onClick = { onRetry(model) }, enabled = view.canRetry,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("server-retry-model"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.action.container, contentColor = colors.action.content),
                    ) { ServerButtonLabel(Icons.Filled.Replay, stringResource(R.string.common_retry)) }
                }
            }
        }
    }
}

@Composable
private fun variantLabel(model: ServerModel): String = listOfNotNull(
    model.quantization ?: model.file.fileName,
    model.file.format.displayName.takeIf { model.quantization != null },
    model.file.sizeBytes.takeIf { it > 0 }?.let { Formatters.formatBytes(it, LocalContext.current.resources) },
).joinToString(" · ")

@Composable
private fun QueueSummary(route: ServerRouteSnapshot?) {
    val source = when (route?.active) {
        ServerTurnSource.API -> "API"
        ServerTurnSource.CHAT -> stringResource(R.string.nav_chat)
        ServerTurnSource.VOICE -> stringResource(R.string.voice_mode_title)
        ServerTurnSource.GAME -> stringResource(R.string.games_title)
        ServerTurnSource.SWITCH -> stringResource(R.string.server_model)
        null -> null
    }
    val colors = LocalServerDetailColors.current
    Column(Modifier.fillMaxWidth().testTag("server-queue"), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            if (source == null) stringResource(R.string.server_queue_no_activity)
            else stringResource(R.string.server_queue_activity, source),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            stringResource(R.string.server_queue_waiting, route?.waiting ?: 0),
            color = colors.soft,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun ServerGuideLink(onClick: () -> Unit) {
    val colors = LocalServerDetailColors.current
    Surface(
        onClick = onClick, modifier = Modifier.fillMaxWidth().testTag("server-open-guide"),
        shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, colors.line),
        color = colors.card, contentColor = colors.accent,
    ) {
        Row(
            Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(20.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.server_guide_title), fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.server_motion_guide_hint), color = colors.soft,
                    style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccessPicker(
    access: ServerAccess,
    relay: TextFieldState,
    validRelay: Boolean,
    enabled: Boolean,
    internetEnabled: Boolean,
    onAccess: (ServerAccess) -> Unit,
) {
    val colors = LocalServerDetailColors.current
    ServerDetailCard {
        ServerCardLabel(stringResource(R.string.server_access))
        FlowRow(Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            serverAccessModes(internetEnabled).forEach { mode ->
                val selected = access == mode
                FilterChip(
                    selected = selected, onClick = { if (!selected) onAccess(mode) },
                    label = { Text(stringResource(mode.label()), fontWeight = FontWeight.SemiBold) },
                    leadingIcon = {
                        Icon(when (mode) {
                            ServerAccess.PHONE -> Icons.Filled.Smartphone
                            ServerAccess.WIFI -> Icons.Filled.Wifi
                            ServerAccess.INTERNET -> Icons.Filled.Language
                        }, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                    },
                    enabled = enabled,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("server-access-" + mode.name),
                    shape = RoundedCornerShape(12.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = colors.card, labelColor = colors.accent, selectedContainerColor = colors.selected.container,
                        selectedLabelColor = colors.selected.content,
                        iconColor = colors.accent, selectedLeadingIconColor = colors.selected.content,
                    ),
                    border = BorderStroke(1.dp, if (selected) colors.accent else colors.line),
                )
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth().testTag("server-access-notes"),
            shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = colors.ink,
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (access) {
                    ServerAccess.PHONE -> AccessPoint(stringResource(R.string.server_phone_hint))
                    ServerAccess.WIFI -> {
                        AccessPoint(stringResource(R.string.server_wifi_reach))
                        AccessPoint(stringResource(R.string.server_wifi_hint))
                    }
                    ServerAccess.INTERNET -> {
                        AccessPoint(stringResource(R.string.server_internet_reach))
                        AccessPoint(stringResource(R.string.server_internet_hint))
                    }
                }
            }
        }
        if (access == ServerAccess.INTERNET) {
            val bad = relay.text.isNotEmpty() && !validRelay
            OutlinedSecureTextField(
                state = relay,
                inputTransformation = remember(relay) { PrivateRelayInput(relay) },
                modifier = Modifier.fillMaxWidth().testTag("server-relay"),
                label = { Text(stringResource(R.string.server_relay)) },
                supportingText = { Text(stringResource(if (bad) R.string.server_relay_invalid else R.string.server_relay_help)) },
                isError = bad,
                enabled = enabled,
                textObfuscationMode = TextObfuscationMode.Hidden,
                shape = RoundedCornerShape(12.dp),
            )
        }
        HorizontalDivider(color = colors.line)
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            AccessPoint(stringResource(R.string.server_model_scope), secondary = true)
            AccessPoint(stringResource(R.string.server_shared_queue), secondary = true)
            AccessPoint(stringResource(R.string.server_duration), secondary = true)
        }
    }
}

@Composable
private fun AccessPoint(text: String, secondary: Boolean = false) {
    val color = if (secondary) LocalServerDetailColors.current.soft else LocalContentColor.current
    val style = if (secondary) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.padding(top = 7.dp).size(4.dp).background(color, RoundedCornerShape(50)))
        Text(text, style = style, color = color)
    }
}

/** A password field hides pixels, but its raw input is still in Compose's autofill semantics. */
private class PrivateRelayInput(private val state: TextFieldState) : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        if (length > 2048) revertAllChanges()
    }

    override fun SemanticsPropertyReceiver.applySemantics() {
        val masked = AnnotatedString("•".repeat(state.text.length))
        inputText = masked
        editableText = masked
        isSensitiveData = true
        FillableData.createFromText("")?.let { fillableData = it }
    }
}

@Composable
internal fun SectionTitle(res: Int) {
    Text(
        stringResource(res), Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold
    )
}

internal fun ServerAccess.label() = when (this) {
    ServerAccess.PHONE -> R.string.server_phone
    ServerAccess.WIFI -> R.string.server_wifi
    ServerAccess.INTERNET -> R.string.server_internet
}
