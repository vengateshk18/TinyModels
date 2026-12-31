package com.ai.tinymodels.feature.server

import com.ai.tinymodels.core.ads.TopAd
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Layers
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
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.fillableData
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.inputText
import androidx.compose.ui.semantics.isSensitiveData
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
    val timeUp by AppServerController.timeUp.collectAsStateWithLifecycle()
    val limit by viewModel.limit.collectAsStateWithLifecycle()
    val extras by viewModel.extras.collectAsStateWithLifecycle()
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
        limit = limit,
        // Also counts for the next session; a running one follows at once.
        onLimit = { viewModel.setLimit(it); AppServerController.setLimit(it) },
        timeUp = timeUp,
        abilities = extras,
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
                !denied && AppServerController.start(context, model, access, relay, limit)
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
    limit: Int? = null,
    onLimit: (Int?) -> Unit = {},
    timeUp: Boolean = false,
    abilities: ServerAbilities = ServerAbilities(),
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
    val described by produceState(abilities, abilities, presentation.model?.path) {
        value = withContext(Dispatchers.IO) { abilities.with(presentation.model) }
    }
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
            ServerFailure.TOO_HOT -> R.string.server_too_hot
            ServerFailure.LOW_MEMORY -> R.string.server_low_memory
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
                        actions = {
                            IconButton(onOpenGuide) { Icon(Icons.AutoMirrored.Filled.MenuBook, stringResource(R.string.server_guide_short_title)) }
                        },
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
                            val button = Modifier.widthIn(max = 1068.dp).fillMaxWidth().heightIn(min = 52.dp).testTag(actionTag)
                            if (motion.action == ServerFooterAction.STOP) {
                                OutlinedButton(
                                    onClick = onStop, modifier = button,
                                    shape = RoundedCornerShape(14.dp), border = BorderStroke(1.5.dp, colors.error),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.card, contentColor = colors.error),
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
                val scene = serverScene(motion.hero, presentation.phase, running?.wifiLost == true, timeUp)
                val low = maxHeight < 480.dp
                val hero: @Composable () -> Unit = {
                    ServerHero(
                        scene, presentation.model, running, route?.active, startupError,
                        showProgress = motion.progress == ServerProgress.STATUS, artHeight = if (low) 116.dp else SCENE_HEIGHT,
                    )
                }
                val modelCard: @Composable () -> Unit = {
                    if (motion.model) ModelCard(
                        presentation, running != null, showProgress = motion.progress == ServerProgress.MODEL,
                        onPick = { pickerOpen = true }, onRetry = switchModel,
                    )
                }
                val setup: @Composable () -> Unit = {
                    if (motion.access) {
                        AccessPicker(access, relay, validRelay, enabled = !waiting, internetEnabled = internetEnabled) {
                            pickedAccess = it
                            relay.clearText()
                        }
                        LimitRow(limit, onLimit)
                        ServerRow(Icons.Filled.Layers, stringResource(R.string.server_sources), stringResource(R.string.server_shared_queue))
                    }
                }
                val connection: @Composable () -> Unit = {
                    if (motion.connection && running != null) ServerAddress(running)
                }
                val clients: @Composable () -> Unit = {
                    if (motion.connection && running != null) ClientSetup(running, openRequest = openClientSetupRequest, onOpened = onClientSetupOpened)
                }
                val session: @Composable () -> Unit = {
                    if (motion.connection && running != null) {
                        QueueCard(route)
                        LimitRow(running.clock?.minutes, onLimit)
                    }
                }
                val offer: @Composable () -> Unit = { if (motion.access || motion.connection) AbilitiesCard(described) }
                val guide: @Composable () -> Unit = { ServerGuideLink(running != null, onOpenGuide) }
                Column(
                    Modifier.widthIn(max = if (wide) 1100.dp else 600.dp)
                        .fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag(if (wide) "server-layout-wide" else "server-layout-compact"),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (!inspection) TopAd(AdPlacement.ServerDetail, eligible = !keyboardOpen)
                    if (wide) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            val side = Modifier.weight(1f)
                            Column(side, verticalArrangement = Arrangement.spacedBy(14.dp)) { hero(); modelCard(); session(); if (motion.access) offer() }
                            Column(side, verticalArrangement = Arrangement.spacedBy(14.dp)) { connection(); clients(); setup(); if (motion.connection) offer(); guide() }
                        }
                    } else {
                        hero(); connection(); modelCard(); setup(); session(); offer(); clients(); guide()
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
    ServerSection(stringResource(R.string.server_access), Modifier.selectableGroup()) {
        serverAccessModes(internetEnabled).forEach { mode -> AccessRow(mode, access == mode, enabled) { if (access != mode) onAccess(mode) } }
        val warning = when (access) {
            ServerAccess.PHONE -> null
            ServerAccess.WIFI -> R.string.server_wifi_hint
            ServerAccess.INTERNET -> R.string.server_internet_hint
        }
        if (warning != null) Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 11.dp).testTag("server-access-notes"),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.WarningAmber, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Text(stringResource(warning), color = MaterialTheme.colorScheme.onTertiaryContainer, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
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
        Text(stringResource(R.string.server_model_scope), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall, color = colors.soft)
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
