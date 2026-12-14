package com.ai.tinymodels.feature.server

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.FillableData
import androidx.compose.ui.autofill.createFromText
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.rememberServerStartAd
import com.ai.tinymodels.core.ui.components.bottomSheetTopSafePadding
import com.ai.tinymodels.feature.server.relay.isValidRelayUrl

@Composable
internal fun AppServerScreen(
    onBack: () -> Unit,
    onBrowseModels: () -> Unit,
    preferredPath: String? = null,
    allowStartAd: Boolean = true,
    viewModel: ServerModelsViewModel = hiltViewModel()
) {
    val models by viewModel.models.collectAsStateWithLifecycle()
    val state by AppServerController.state.collectAsStateWithLifecycle()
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
) {
    var choice by rememberSaveable(preferredPath) { mutableStateOf(preferredPath) }
    var access by rememberSaveable { mutableStateOf(ServerAccess.PHONE) }
    // Deliberately do not use rememberTextFieldState: it saves the private setup URL.
    val relay = remember { TextFieldState() }
    var pickerOpen by remember { mutableStateOf(false) }
    val selected = selectedServerModel(models.orEmpty(), choice)
    val validRelay = remember(relay.text) { isValidRelayUrl(relay.text.toString()) }
    val busy = state == ServerState.Starting || state == ServerState.Connecting || state == ServerState.Stopping
    val sharing = state is ServerState.Running || busy
    val canStart = !waiting && selected != null && (access != ServerAccess.INTERNET || validRelay)
    val colors = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    androidx.compose.runtime.LaunchedEffect(sharing) { scroll.scrollTo(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
                title = { Text(stringResource(R.string.server_title), fontWeight = FontWeight.SemiBold) }
            )
        },
        bottomBar = {
            if (sharing || !models.isNullOrEmpty()) {
                Box(
                    Modifier.fillMaxWidth().background(colors.surface)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Button(
                        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(min = 54.dp)
                            .testTag(if (sharing) "server-stop" else "server-start"),
                        enabled = state != ServerState.Stopping && (sharing || canStart),
                        colors = if (sharing) ButtonDefaults.buttonColors(
                            containerColor = colors.errorContainer, contentColor = colors.onErrorContainer
                        ) else ButtonDefaults.buttonColors(),
                        onClick = {
                            if (sharing) onStop()
                            else if (selected != null && canStart) {
                                onStart(selected, access, relay.text.toString().trim().takeIf { access == ServerAccess.INTERNET })
                                relay.clearText()
                            }
                        }
                    ) {
                        Icon(if (sharing) Icons.Filled.Stop else Icons.Filled.PlayArrow, null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(when {
                                state == ServerState.Stopping -> R.string.server_stopping
                                busy -> R.string.common_cancel
                                sharing -> R.string.server_stop
                                access == ServerAccess.INTERNET -> R.string.server_create_link
                                else -> R.string.server_start
                            }),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }
    ) { insets ->
        BoxWithConstraints(
            Modifier.fillMaxSize().padding(insets),
            contentAlignment = Alignment.TopCenter
        ) {
            val wide = maxWidth >= 680.dp && LocalDensity.current.fontScale <= 1.5f
            val hero: @Composable () -> Unit = {
                ServerStatus(state, wifiDenied && access == ServerAccess.WIFI)
                if (state is ServerState.Running) ServerAddress(state)
                else if (!busy) {
                    when {
                        models == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        models.isEmpty() -> {
                            Text(stringResource(R.string.server_no_models))
                            TextButton(onClick = onBrowseModels) { Text(stringResource(R.string.chat_browse_models)) }
                        }
                        else -> ModelCard(selected, onClick = { pickerOpen = true })
                    }
                }
            }
            val body: @Composable () -> Unit = {
                when {
                    state is ServerState.Running -> ClientSetup(state)
                    busy -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    !models.isNullOrEmpty() -> AccessPicker(
                        access, relay, validRelay,
                        onAccess = { access = it; relay.clearText() }
                    )
                }
            }
            val panel = Modifier.widthIn(max = if (wide) 1100.dp else 600.dp)
                .fillMaxWidth().verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 12.dp)
            if (wide) {
                Row(panel, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp)) { hero() }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) { body() }
                }
            } else {
                Column(panel, verticalArrangement = Arrangement.spacedBy(20.dp)) { hero(); body() }
            }
        }
    }
    if (pickerOpen && !sharing && !models.isNullOrEmpty()) {
        ModalBottomSheet(
            onDismissRequest = { pickerOpen = false },
            modifier = Modifier.bottomSheetTopSafePadding(),
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Text(
                stringResource(R.string.server_model_pick),
                Modifier.padding(horizontal = 20.dp, vertical = 12.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge
            )
            LazyColumn(Modifier.fillMaxWidth().selectableGroup()) {
                items(models, key = { it.path }) { model ->
                    val checked = model.path == selected?.path
                    Row(
                        Modifier.fillMaxWidth().selectable(checked, role = Role.RadioButton) {
                            choice = model.path
                            pickerOpen = false
                        }.padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ModelLabel(model, Modifier.weight(1f))
                        if (checked) Icon(Icons.Filled.Check, null, tint = colors.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelCard(model: ServerModel?, onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(R.string.server_model)
        Surface(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().testTag("server-model"),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Row(
                Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Memory, null, tint = MaterialTheme.colorScheme.primary)
                if (model != null) ModelLabel(model, Modifier.weight(1f))
                else Text(stringResource(R.string.server_model_pick), Modifier.weight(1f))
                Icon(Icons.Filled.ArrowDropDown, null)
            }
        }
    }
}

@Composable
private fun ModelLabel(model: ServerModel, modifier: Modifier) {
    Column(modifier) {
        Text(model.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            model.path.substringAfterLast('/'),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AccessPicker(
    access: ServerAccess,
    relay: TextFieldState,
    validRelay: Boolean,
    onAccess: (ServerAccess) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(R.string.server_access)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.surfaceContainer)
                .selectableGroup().animateContentSize()
        ) {
            ServerAccess.entries.forEach { mode ->
                val selected = access == mode
                val color by animateColorAsState(
                    if (selected) colors.secondaryContainer else colors.surfaceContainer,
                    label = "access"
                )
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(selected, role = Role.RadioButton) { if (!selected) onAccess(mode) }
                        .background(color).padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("server-access-" + mode.name),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(when (mode) {
                        ServerAccess.PHONE -> Icons.Filled.PhoneAndroid
                        ServerAccess.WIFI -> Icons.Filled.Wifi
                        ServerAccess.INTERNET -> Icons.Filled.Language
                    }, null, tint = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant)
                    Text(
                        stringResource(mode.label()), Modifier.weight(1f),
                        color = if (selected) colors.onSecondaryContainer else colors.onSurface,
                        style = MaterialTheme.typography.titleMedium
                    )
                    RadioButton(selected = selected, onClick = null)
                }
            }
        }
        Text(
            stringResource(when (access) {
                ServerAccess.PHONE -> R.string.server_phone_hint
                ServerAccess.WIFI -> R.string.server_wifi_hint
                ServerAccess.INTERNET -> R.string.server_internet_hint
            }),
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
        if (access == ServerAccess.INTERNET) {
            val bad = relay.text.isNotEmpty() && !validRelay
            OutlinedSecureTextField(
                state = relay,
                inputTransformation = remember(relay) { PrivateRelayInput(relay) },
                modifier = Modifier.fillMaxWidth().testTag("server-relay"),
                label = { Text(stringResource(R.string.server_relay)) },
                supportingText = { Text(stringResource(if (bad) R.string.server_relay_invalid else R.string.server_relay_help)) },
                isError = bad,
                textObfuscationMode = TextObfuscationMode.Hidden,
                shape = RoundedCornerShape(16.dp)
            )
        }
        Text(stringResource(R.string.server_duration), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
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

@Composable
private fun ServerStatus(state: ServerState, permissionDenied: Boolean) {
    val colors = MaterialTheme.colorScheme
    val failure = (state as? ServerState.Failed)?.reason
    val error = failure != null || permissionDenied
    val title = when {
        error -> R.string.server_failed
        state == ServerState.Stopping -> R.string.server_stopping
        state == ServerState.Starting -> R.string.server_loading
        state == ServerState.Connecting -> R.string.server_connecting
        state is ServerState.Running -> R.string.server_active
        else -> R.string.server_stopped
    }
    val hint = when {
        permissionDenied -> R.string.server_no_permission
        state is ServerState.Running -> state.access.label()
        else -> when (failure) {
            ServerFailure.NO_WIFI -> R.string.server_no_wifi
            ServerFailure.START_FAILED -> R.string.server_start_failed
            ServerFailure.RELAY_FAILED -> R.string.server_relay_failed
            ServerFailure.MODEL_BUSY -> R.string.server_model_busy
            ServerFailure.MODEL_UNAVAILABLE -> R.string.server_model_unavailable
            null -> R.string.server_subtitle
        }
    }
    val tint = if (error) colors.onErrorContainer else colors.onPrimaryContainer
    val bg by animateColorAsState(
        if (error) colors.errorContainer else colors.primaryContainer, label = "status"
    )
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(bg, bg.copy(alpha = .76f))))
            .animateContentSize().padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (state is ServerState.Running || state == ServerState.Starting || state == ServerState.Connecting) {
                val transition = rememberInfiniteTransition(label = "running")
                val pulse by transition.animateFloat(
                    0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
                    label = "heartbeat"
                )
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(tint.copy(alpha = .2f * (1f - pulse)), size.minDimension * (.34f + pulse * .16f))
                }
            }
            Icon(Icons.Filled.Dns, null, tint = tint, modifier = Modifier.size(30.dp))
        }
        Column(
            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(stringResource(title), color = tint, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(stringResource(hint), color = tint, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
