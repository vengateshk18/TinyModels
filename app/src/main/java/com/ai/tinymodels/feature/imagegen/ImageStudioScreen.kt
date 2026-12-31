package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.core.imagegen.supportsStartImage
import androidx.compose.foundation.layout.height
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.ui.res.pluralStringResource
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.ExitBreak
import com.ai.tinymodels.core.ads.rememberExitAd
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.imagegen.ImageModelRecommender
import com.ai.tinymodels.core.inference.ImageRuntimeAccess
import com.ai.tinymodels.feature.server.serverRefusesPicturesNow
import com.ai.tinymodels.core.ui.components.safeDrawingInsets
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.data.imagegen.GeneratedImage
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.feature.home.components.thermalLabelRes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
internal fun ImageStudioScreen(
    onBack: () -> Unit,
    onGallery: () -> Unit,
    onUseInChat: (String) -> Unit,
    initialImageId: String? = null,
    showModels: Boolean = false,
    onSetAsBackground: ((String) -> Unit)? = null,
    benchmark: Boolean = false,
    preferredModelId: String? = null,
    onRepeatConsumed: () -> Unit = {},
    fromChat: Boolean = false,
    onOpenStorage: (() -> Unit)? = null,
    viewModel: ImageGenerationViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val active = state as? StudioState.Active
    val sharing = serverRefusesPicturesNow()
    LaunchedEffect(sharing) { viewModel.refreshServerBlocker(sharing) }
    val installed by viewModel.installed.collectAsStateWithLifecycle()
    val keepAwake by remember(viewModel) { viewModel.keepAwake }.collectAsStateWithLifecycle(true)
    val view = LocalView.current
    DisposableEffect(view, active != null, keepAwake) {
        if (active != null && keepAwake) view.keepScreenOn = true
        onDispose { if (active != null && keepAwake) view.keepScreenOn = false }
    }
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var recheckOnResume by rememberSaveable { mutableStateOf(false) }
    val openStorage = onOpenStorage?.let { open ->
        {
            recheckOnResume = true
            open()
        }
    }
    val recheckStorage: () -> Unit = { scope.launch { viewModel.recheckStorage() } }
    LaunchedEffect(owner, viewModel) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (recheckOnResume) {
                viewModel.recheckStorage()
                recheckOnResume = false
            }
            while (isActive) {
                viewModel.refreshDevice()
                delay(5_000)
            }
        }
    }

    // Null until the installed list is known, then Hub (pick a model) or Create (use it).
    var page by rememberSaveable { mutableStateOf<StudioPage?>(null) }
    var hiddenResult by rememberSaveable { mutableStateOf<String?>(null) }
    val done = state as? StudioState.Done
    val imageResult = done?.imageId
    LaunchedEffect(installed, active != null) {
        val list = installed ?: return@LaunchedEffect
        when {
            page == null -> page = studioStartPage(
                hasInstalledModel = list.isNotEmpty(),
                modelsOnly = showModels,
                wantsCreate = benchmark || preferredModelId != null || initialImageId != null || imageResult != null,
                running = active != null,
            )
            active != null -> page = StudioPage.Create
            list.isEmpty() && page == StudioPage.Create -> page = StudioPage.Hub
        }
    }
    LaunchedEffect(preferredModelId) {
        viewModel.preferred(preferredModelId)
        if (preferredModelId != null && page != null) page = StudioPage.Create
    }
    LaunchedEffect(initialImageId) {
        if (initialImageId != null) {
            viewModel.reuse(initialImageId)
            onRepeatConsumed()
            hiddenResult = imageResult
            if (page != null) page = StudioPage.Create
        }
    }

    if (viewModel.safetySetupRequired) {
        val progress = viewModel.safetyDownloadPercent
        AlertDialog(
            onDismissRequest = viewModel::dismissSafetySetup,
            title = { Text(stringResource(R.string.image_safety_download_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.image_safety_download_body))
                    if (progress != null) {
                        if (progress == 100) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                    }
                    if (viewModel.safetyDownloadFailed) {
                        Text(stringResource(R.string.image_safety_download_failed), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                if (progress == null) TextButton(onClick = viewModel::downloadSafetyWeights) {
                    Text(stringResource(if (viewModel.safetyDownloadFailed) R.string.common_retry else R.string.image_safety_download_action))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissSafetySetup) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }

    var confirmRelease by remember { mutableStateOf(false) }
    if (confirmRelease) {
        AlertDialog(
            onDismissRequest = { confirmRelease = false },
            title = { Text(stringResource(R.string.image_studio_release_idle)) },
            text = { Text(stringResource(R.string.image_studio_release_idle_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRelease = false
                    viewModel.releaseIdleModelAndRetry()
                }) { Text(stringResource(R.string.image_studio_release_idle)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRelease = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    val currentPage = page ?: StudioPage.Hub
    var showBackDialog by rememberSaveable(active?.id) { mutableStateOf(false) }
    val backStep = studioBackStep(currentPage, active?.phase)
    // A result only has an image ID once the picture is saved in the gallery.
    val finishedImage = imageResult.takeIf {
        it != hiddenResult && currentPage == StudioPage.Create && active == null && !benchmark && !fromChat
    }
    val finishedTest = done?.takeIf { benchmark && currentPage == StudioPage.Create && active == null }?.let { "${it.elapsedMs} ${it.hashCode()}" }
    val leaveResult = if (benchmark) rememberExitAd(ExitBreak.BenchmarkResult, finishedTest) else rememberExitAd(ExitBreak.FinishedImage, finishedImage)
    val back: () -> Unit = {
        when (backStep) {
            StudioBackStep.Leave -> onBack()
            StudioBackStep.ToHub -> leaveResult { page = StudioPage.Hub }
            StudioBackStep.ConfirmStop, StudioBackStep.ShowStatus -> showBackDialog = true
        }
    }
    BackHandler(enabled = backStep != StudioBackStep.Leave, onBack = back)
    if (showBackDialog && active != null) {
        if (backStep == StudioBackStep.ShowStatus) {
            AlertDialog(
                onDismissRequest = { showBackDialog = false },
                title = { Text(stringResource(studioPhaseTitle(active.phase))) },
                text = { Text(stringResource(R.string.image_studio_finishing_back)) },
                confirmButton = {
                    TextButton(onClick = { showBackDialog = false }) { Text(stringResource(R.string.common_ok)) }
                },
            )
        } else {
            AlertDialog(
                onDismissRequest = { showBackDialog = false },
                title = { Text(stringResource(if (active.benchmark) R.string.benchmark_stop_title
                    else R.string.image_studio_stop)) },
                text = { Text(stringResource(if (active.benchmark) R.string.benchmark_stop_body
                    else R.string.image_studio_stop_body)) },
                confirmButton = {
                    TextButton(onClick = { showBackDialog = false; viewModel.cancel(active.id) }) {
                        Text(stringResource(if (active.benchmark) R.string.benchmark_stop
                            else R.string.image_studio_stop_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showBackDialog = false }) {
                        Text(stringResource(if (active.benchmark) R.string.benchmark_continue
                            else R.string.image_studio_keep_creating))
                    }
                },
            )
        }
    }

    val selected = viewModel.chosen?.takeIf { installed?.contains(it.id) == true }
        ?: viewModel.installedManifests.firstOrNull { viewModel.fit(it, true)?.canGenerate == true }
        ?: viewModel.installedManifests.firstOrNull()
        ?: viewModel.chosen
        ?: ImageModelCatalog.entries.first()
    val ready = installed?.contains(selected.id) == true
    val fit = viewModel.fit(selected, ready)
    val seedValid = viewModel.seed.isEmpty() || viewModel.seed.toIntOrNull() != null
    val blocker = studioGenerateBlocker(
        busy = viewModel.busy || viewModel.recheckingStorage, ready = ready, fit = fit,
        benchmark = benchmark, hasPrompt = viewModel.prompt.isNotBlank(), validSeed = seedValid,
        serverSharing = sharing,
    )
    val focus = LocalFocusManager.current
    val create: () -> Unit = {
        focus.clearFocus()
        // MainActivity already handles the optional notification permission. Start only
        // from this visible tap, never from a delayed permission result or a restored route.
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            viewModel.generate(selected, benchmark)
        }
    }

    val colors = MaterialTheme.colorScheme
    val title = when {
        currentPage == StudioPage.Create && benchmark -> R.string.image_entry_benchmark
        currentPage == StudioPage.Create -> R.string.image_entry_studio
        showModels -> R.string.image_entry_models
        else -> R.string.image_studio_title
    }
    Scaffold(
        containerColor = colors.surfaceContainerLow,
        contentWindowInsets = safeDrawingInsets,
        topBar = {
            StudioTopBar(stringResource(title), onBack = back) {
                IconButton(onClick = onGallery, enabled = active == null && !viewModel.busy) {
                    Icon(Icons.Outlined.Collections, stringResource(R.string.image_gallery_title))
                }
            }
        },
        bottomBar = {
            AnimatedVisibility(
                currentPage == StudioPage.Create && page != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                StudioBottomBar(
                    running = active,
                    blocker = blocker.takeIf { !(benchmark && it == StudioGenerateBlocker.PromptMissing) },
                    blockerText = blocker?.let { studioBlockerText(it, fit, viewModel.recheckingStorage) },
                    benchmark = benchmark,
                    onCreate = create,
                    onCancel = { active?.let { viewModel.cancel(it.id) } },
                )
            }
        },
    ) { padding ->
        BoxWithConstraints(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val wide = maxWidth >= 680.dp && maxWidth >= 510.dp * LocalDensity.current.fontScale
            val compact = maxHeight < 510.dp
            if (page == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
                return@BoxWithConstraints
            }
            AnimatedContent(
                targetState = currentPage,
                transitionSpec = {
                    val forward = targetState == StudioPage.Create
                    (slideInHorizontally(tween(360)) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(300, delayMillis = 60)))
                        .togetherWith(slideOutHorizontally(tween(300)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(180)))
                },
                label = "Studio page",
            ) { shownPage ->
                val scroll = rememberScrollState()
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Column(
                        Modifier.widthIn(max = if (wide) 960.dp else 600.dp).fillMaxWidth()
                            .verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        if (shownPage == StudioPage.Hub) {
                            if (sharing && (!showModels || benchmark)) StudioMessage(R.string.image_studio_stop_server)
                            StudioHub(
                                vm = viewModel,
                                installed = installed,
                                selectedId = selected.id.takeIf { ready },
                                onUse = { model ->
                                    viewModel.select(model)
                                    hiddenResult = imageResult
                                    page = StudioPage.Create
                                },
                                onOpenStorage = openStorage,
                                compact = compact,
                            )
                        } else {
                            LaunchedEffect(active?.id, imageResult) { scroll.animateScrollTo(0) }
                            StudioCreatePage(
                                vm = viewModel,
                                model = selected,
                                installed = installed.orEmpty(),
                                state = state,
                                benchmark = benchmark,
                                sharing = sharing,
                                fit = fit,
                                showResult = imageResult != null && imageResult != hiddenResult,
                                wide = wide,
                                fromChat = fromChat,
                                onUseInChat = onUseInChat,
                                onSetAsBackground = onSetAsBackground,
                                onMoreModels = { page = StudioPage.Hub },
                                onEditPrompt = { hiddenResult = imageResult },
                                onRetry = create,
                                retryEnabled = blocker == null,
                                createPageActive = currentPage == StudioPage.Create && shownPage == currentPage,
                                onRelease = { confirmRelease = true },
                                onOpenStorage = openStorage,
                                onRecheckStorage = recheckStorage,
                            )
                        }
                    }
                }
            }
        }
    }
}

@StringRes
private fun studioBlockerText(reason: StudioGenerateBlocker, fit: ImageModelFit?, rechecking: Boolean): Int = when (reason) {
    StudioGenerateBlocker.ServerSharing -> R.string.image_studio_stop_server
    StudioGenerateBlocker.LocalWork -> if (rechecking) R.string.image_studio_checking_device else R.string.image_studio_wait_task
    StudioGenerateBlocker.ModelMissing -> R.string.image_studio_setup
    StudioGenerateBlocker.CheckingDevice -> R.string.image_studio_checking_device
    StudioGenerateBlocker.DeviceFit -> fit?.let(::studioFitText) ?: R.string.image_studio_checking_device
    StudioGenerateBlocker.PromptMissing -> R.string.image_studio_prompt_needed
    StudioGenerateBlocker.InvalidSeed -> R.string.image_studio_invalid_seed
}

/** Always at the bottom of the create page: Create, or Cancel while an image is being made. */
@Composable
private fun StudioBottomBar(
    running: StudioState.Active?,
    blocker: StudioGenerateBlocker?,
    @StringRes blockerText: Int?,
    benchmark: Boolean,
    onCreate: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surfaceContainer,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        shadowElevation = 12.dp,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)
                .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow)),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val shownText = rememberLastNonNull(blockerText)
            AnimatedVisibility(
                running == null && blocker != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Text(
                    shownText?.let { stringResource(it) }.orEmpty(),
                    Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = if (blocker == StudioGenerateBlocker.DeviceFit || blocker == StudioGenerateBlocker.InvalidSeed)
                        colors.error else colors.onSurfaceVariant,
                )
            }
            AnimatedContent(
                targetState = running != null,
                transitionSpec = {
                    (fadeIn(tween(240, delayMillis = 60)) + scaleIn(initialScale = .92f))
                        .togetherWith(fadeOut(tween(140)) + scaleOut(targetScale = .96f))
                },
                label = "Bottom action",
            ) { isRunning ->
                if (isRunning) {
                    val cancellable = studioBackAction(running?.phase) == StudioBackAction.ConfirmStop
                    OutlinedButton(
                        onClick = onCancel,
                        enabled = cancellable,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Icon(Icons.Outlined.Close, null, Modifier.padding(end = 8.dp).size(20.dp))
                        Text(stringResource(R.string.common_cancel), style = MaterialTheme.typography.titleMedium)
                    }
                } else {
                    StudioCreateButton(
                        text = stringResource(if (benchmark) R.string.benchmark_run else R.string.image_entry_studio),
                        icon = if (benchmark) Icons.Outlined.Speed else Icons.Outlined.AutoAwesome,
                        enabled = blocker == null,
                        onClick = onCreate,
                    )
                }
            }
        }
    }
}

/** The create page: progress while running, the result when one is ready, otherwise the editor. */
@Composable
private fun StudioCreatePage(
    vm: ImageGenerationViewModel,
    model: ImageModelManifest,
    installed: List<String>,
    state: StudioState,
    benchmark: Boolean,
    sharing: Boolean,
    fit: ImageModelFit?,
    showResult: Boolean,
    wide: Boolean,
    fromChat: Boolean,
    onUseInChat: (String) -> Unit,
    onSetAsBackground: ((String) -> Unit)?,
    onMoreModels: () -> Unit,
    onEditPrompt: () -> Unit,
    onRetry: () -> Unit,
    retryEnabled: Boolean,
    createPageActive: Boolean,
    onRelease: () -> Unit,
    onOpenStorage: (() -> Unit)?,
    onRecheckStorage: () -> Unit,
) {
    val active = state as? StudioState.Active
    val done = state as? StudioState.Done
    val failed = state as? StudioState.Failed
    val mode = when {
        active != null -> CreateMode.Running
        showResult -> CreateMode.Result
        else -> CreateMode.Editing
    }
    val lastActive = rememberLastNonNull(active)
    AnimatedContent(
        targetState = mode,
        transitionSpec = {
            (fadeIn(tween(340, delayMillis = 90)) + scaleIn(initialScale = .95f, animationSpec = tween(340, delayMillis = 90)))
                .togetherWith(fadeOut(tween(160)) + scaleOut(targetScale = 1.02f, animationSpec = tween(160)))
                .using(SizeTransform(clip = false))
        },
        label = "Create mode",
    ) { shown ->
        when (shown) {
            CreateMode.Running -> lastActive?.let { StudioProgressStage(it, vm.prompt) }
            CreateMode.Result -> {
                val made = done?.imageIds.orEmpty()
                var shownId by rememberSaveable(done?.imageId) { mutableStateOf(done?.imageId) }
                val imageId = shownId
                if (imageId != null) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (made.size > 1) StudioResultStrip(vm, made, imageId) { shownId = it }
                    key(imageId) {
                    val image by remember(imageId) { vm.observeImage(imageId) }.collectAsStateWithLifecycle(null)
                    image?.let {
                        ResultPanel(
                            image = it, vm = vm, model = model, onUseInChat = onUseInChat,
                            onSetAsBackground = onSetAsBackground, wide = wide, fromChat = fromChat,
                            stats = done, onEditPrompt = onEditPrompt,
                            resultAdActive = createPageActive && mode == CreateMode.Result,
                        )
                    }
                    }
                }
            }
            CreateMode.Editing -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                val ready = model.id in installed
                val blocker = vm.runtimeBlocker?.takeIf { ready && !sharing }
                val shownBlocker = rememberLastNonNull(blocker)
                AnimatedVisibility(blocker != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    shownBlocker?.let { StudioRuntimeMessage(it, !vm.busy, onRelease) }
                }
                val error = (vm.error ?: failed?.reason).takeUnless { sharing && it == StudioError.SERVER_SHARING }
                val shownError = rememberLastNonNull(error)
                AnimatedVisibility(error != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    if (shownError != null) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (vm.error == null) failed?.attempt?.let { StudioFailureRecap(it, vm) }
                        if (shownError != StudioError.BUSY || blocker == null) {
                            StudioMessage(studioErrorText(shownError), true)
                        }
                        if (shownError == StudioError.STORAGE) {
                            StudioStorageActions(onOpenStorage, onRecheckStorage, !vm.busy && !vm.recheckingStorage)
                        } else if (failed != null && vm.error == null) {
                            FilledTonalButton(onClick = onRetry, enabled = retryEnabled) {
                                Icon(Icons.Outlined.Refresh, null, Modifier.padding(end = 8.dp).size(18.dp))
                                Text(stringResource(R.string.image_result_try_again))
                            }
                        }
                    }
                }
                AnimatedVisibility(state is StudioState.Cancelled, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    StudioMessage(R.string.image_studio_cancelled)
                }
                if (done != null && done.imageId == null) StudioRunStats(done)
                if (fit == ImageModelFit.INSUFFICIENT_STORAGE && vm.error != StudioError.STORAGE) {
                    StudioStorageActions(onOpenStorage, onRecheckStorage, !vm.busy && !vm.recheckingStorage)
                }
                StudioModelStrip(
                    selected = model,
                    models = vm.installedManifests.filter { it.id in installed },
                    enabled = !vm.busy,
                    onSelect = vm::select,
                    onMore = onMoreModels,
                    modifier = Modifier.studioEntrance(0),
                )
                if (benchmark) {
                    StudioCard(Modifier.studioEntrance(1)) { BenchmarkPanel(model, vm) }
                    NativeAdSlot(
                        AdPlacement.ImageBenchmark,
                        eligible = createPageActive && mode == CreateMode.Editing && ready &&
                            !vm.busy && !vm.recheckingStorage && error == null,
                        verticalSpacing = 36.dp,
                    )
                } else {
                    StudioPromptCard(vm, Modifier.studioEntrance(1))
                    StudioStyleCard(vm.style, vm::updateStyle, Modifier.studioEntrance(2))
                    StudioShapeCard(vm, model, Modifier.studioEntrance(3))
                    val qualities = studioQualityOptions(model)
                    if (qualities.isNotEmpty()) {
                        StudioQualityCard(model, qualities, vm.quality, vm::updateQuality, Modifier.studioEntrance(4))
                    }
                    val pickStart = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                        uri?.let(vm::pickStartPicture)
                    }
                    StudioStartCard(vm, model, {
                        pickStart.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, Modifier.studioEntrance(5))
                    StudioAdvancedCard(vm, model, Modifier.studioEntrance(6))
                    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                    NativeAdSlot(
                        AdPlacement.ImagePrompt,
                        eligible = createPageActive && mode == CreateMode.Editing && ready &&
                            !fromChat && !keyboardOpen && !vm.busy && !vm.recheckingStorage && error == null,
                        verticalSpacing = 36.dp,
                    )
                }
            }
        }
    }
}

private enum class CreateMode { Editing, Running, Result }

@Composable
internal fun StudioCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
internal fun CardTitle(icon: androidx.compose.ui.graphics.vector.ImageVector, @StringRes title: Int, @StringRes help: Int? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
        }
        if (help != null) {
            Text(stringResource(help), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Every downloaded model, one tap to switch, and a way back to get more. */
@Composable
private fun StudioModelStrip(
    selected: ImageModelManifest,
    models: List<ImageModelManifest>,
    enabled: Boolean,
    onSelect: (ImageModelManifest) -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.image_gallery_model), Modifier.padding(start = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(end = 8.dp)) {
            items(models, key = { it.id }) { choice ->
                val chosen = choice.id == selected.id
                val container by animateColorAsState(if (chosen) colors.secondaryContainer else colors.surface, label = "Model tint")
                val edge by animateColorAsState(if (chosen) colors.primary else colors.outlineVariant.copy(alpha = .6f), label = "Model edge")
                val interaction = remember { MutableInteractionSource() }
                Surface(
                    onClick = { onSelect(choice) },
                    enabled = enabled,
                    shape = RoundedCornerShape(20.dp),
                    color = container,
                    border = BorderStroke(if (chosen) 1.5.dp else 1.dp, edge),
                    interactionSource = interaction,
                    modifier = Modifier.studioPressScale(interaction).semantics { this.selected = chosen },
                ) {
                    Row(
                        Modifier.padding(start = 10.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        StudioModelGlyph(choice, size = 40.dp)
                        Column(Modifier.widthIn(max = 230.dp)) {
                            Text(studioModelDisplayName(choice), style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(speedLabel(ImageModelRecommender.speed(choice))) + " · " + stepsLabel(choice),
                                style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1)
                        }
                        AnimatedVisibility(chosen, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                            Icon(Icons.Outlined.CheckCircle, null, Modifier.size(20.dp), tint = colors.primary)
                        }
                    }
                }
            }
            item(key = "more") {
                Surface(
                    onClick = onMore,
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, colors.outline),
                ) {
                    Row(
                        Modifier.heightIn(min = 60.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.Add, null, Modifier.size(20.dp), tint = colors.primary)
                        Text(stringResource(R.string.image_studio_more_models), style = MaterialTheme.typography.labelLarge,
                            color = colors.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioPromptCard(vm: ImageGenerationViewModel, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    StudioCard(modifier) {
        CardTitle(Icons.Outlined.Edit, R.string.image_prompt_title)
        OutlinedTextField(
            value = vm.prompt, onValueChange = vm::updatePrompt,
            modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 8,
            placeholder = { Text(stringResource(R.string.image_studio_example)) },
            shape = RoundedCornerShape(18.dp),
            trailingIcon = if (vm.prompt.isNotEmpty()) ({
                IconButton(onClick = { vm.updatePrompt("") }) { Icon(Icons.Outlined.Close, stringResource(R.string.common_close)) }
            }) else null,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (Locale.current.language != "en") {
                Text(stringResource(R.string.image_prompt_english), Modifier.weight(1f).padding(end = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            } else Spacer(Modifier.weight(1f))
            Text(
                stringResource(R.string.image_studio_prompt_count, vm.prompt.length, STUDIO_PROMPT_LIMIT),
                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.Lightbulb, null, Modifier.size(16.dp), tint = colors.tertiary)
            Text(stringResource(R.string.image_prompt_ideas), style = MaterialTheme.typography.labelLarge,
                color = colors.onSurfaceVariant)
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(STUDIO_PROMPT_IDEAS, key = { _, idea -> idea }) { index, idea ->
                val used = vm.prompt.trim() == idea
                val interaction = remember { MutableInteractionSource() }
                Surface(
                    onClick = { vm.updatePrompt(idea) },
                    shape = RoundedCornerShape(16.dp),
                    color = if (used) colors.tertiaryContainer else colors.surfaceContainerHigh,
                    contentColor = if (used) colors.onTertiaryContainer else colors.onSurface,
                    interactionSource = interaction,
                    modifier = Modifier.width(196.dp).studioPressScale(interaction).studioEntrance(index.coerceAtMost(4), lift = 10.dp),
                ) {
                    Text(idea, Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        minLines = 2)
                }
            }
        }
    }
}

private data class StyleLook(val icon: androidx.compose.ui.graphics.vector.ImageVector, val from: Color, val to: Color)

private fun styleLook(style: StudioStyle): StyleLook = when (style) {
    StudioStyle.NONE -> StyleLook(Icons.Outlined.Block, Color(0xFF8E9192), Color(0xFF5F6368))
    StudioStyle.PHOTO -> StyleLook(Icons.Outlined.PhotoCamera, Color(0xFFFFB74D), Color(0xFF8D6E63))
    StudioStyle.CINEMATIC -> StyleLook(Icons.Outlined.Movie, Color(0xFFFF7043), Color(0xFF263238))
    StudioStyle.ANIME -> StyleLook(Icons.Outlined.Face, Color(0xFFF48FB1), Color(0xFF64B5F6))
    StudioStyle.DIGITAL_ART -> StyleLook(Icons.Outlined.Brush, Color(0xFF26C6DA), Color(0xFF7E57C2))
    StudioStyle.WATERCOLOR -> StyleLook(Icons.Outlined.WaterDrop, Color(0xFFA5D6A7), Color(0xFF90CAF9))
    StudioStyle.RENDER_3D -> StyleLook(Icons.Outlined.ViewInAr, Color(0xFFB0BEC5), Color(0xFF5C6BC0))
}

/** Picture tiles, and the exact words a style adds, so it is never a mystery. */
@Composable
private fun StudioStyleCard(selected: StudioStyle, onSelect: (StudioStyle) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    StudioCard(modifier) {
        CardTitle(Icons.Outlined.Palette, R.string.image_studio_style, R.string.image_style_help)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(StudioStyle.entries, key = { it.name }) { style ->
                StyleTile(style, style == selected) { onSelect(style) }
            }
        }
        AnimatedContent(
            targetState = selected,
            transitionSpec = { (fadeIn(tween(220)) + expandVertically()) togetherWith (fadeOut(tween(120)) + shrinkVertically()) },
            label = "Style words",
        ) { style ->
            if (style != StudioStyle.NONE) {
                Surface(shape = RoundedCornerShape(14.dp), color = colors.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.image_style_adds, style.modifiers),
                        Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            } else Spacer(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun StyleTile(style: StudioStyle, chosen: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val look = styleLook(style)
    val interaction = remember { MutableInteractionSource() }
    val scale by animateFloatAsState(if (chosen) 1f else .94f, spring(dampingRatio = .6f, stiffness = Spring.StiffnessMediumLow),
        label = "Style scale")
    val ring by animateDpAsState(if (chosen) 3.dp else 0.dp, label = "Style ring")
    Column(
        Modifier.width(84.dp).semantics { role = Role.RadioButton; this.selected = chosen },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(22.dp),
            interactionSource = interaction,
            color = Color.Transparent,
            modifier = Modifier.size(84.dp).graphicsLayer { scaleX = scale; scaleY = scale }
                .studioPressScale(interaction, .92f)
                .border(ring, colors.primary, RoundedCornerShape(22.dp)),
        ) {
            Box(
                Modifier.fillMaxSize().padding(ring).clip(RoundedCornerShape(19.dp))
                    .background(Brush.linearGradient(listOf(look.from, look.to))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(look.icon, null, Modifier.size(30.dp), tint = Color.White)
                androidx.compose.animation.AnimatedVisibility(
                    chosen,
                    enter = scaleIn(spring(dampingRatio = .5f)) + fadeIn(),
                    exit = scaleOut() + fadeOut(),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                ) {
                    Box(Modifier.size(20.dp).clip(CircleShape).background(colors.primary), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Check, null, Modifier.size(14.dp), tint = colors.onPrimary)
                    }
                }
            }
        }
        Text(stringResource(styleLabel(style)), style = MaterialTheme.typography.labelMedium,
            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
            color = if (chosen) colors.primary else colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StudioQualityCard(
    model: ImageModelManifest,
    options: List<StudioQuality>,
    selected: StudioQuality,
    onSelect: (StudioQuality) -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = selected.takeIf { it in options } ?: StudioQuality.BALANCED
    StudioCard(modifier) {
        CardTitle(Icons.Outlined.HighQuality, R.string.image_studio_quality, R.string.image_quality_help)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, quality ->
                SegmentedButton(
                    selected = quality == current,
                    onClick = { onSelect(quality) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                ) { Text(stringResource(qualityLabel(quality)), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        AnimatedContent(
            targetState = studioSteps(model, current),
            transitionSpec = {
                (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut())
            },
            label = "Quality steps",
        ) { steps ->
            Text(stringResource(R.string.image_studio_quality_steps, steps), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StudioAdvancedCard(vm: ImageGenerationViewModel, model: ImageModelManifest, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    val seedValid = vm.seed.isEmpty() || vm.seed.toIntOrNull() != null
    val rotation by animateFloatAsState(if (open) 180f else 0f, spring(stiffness = Spring.StiffnessMediumLow),
        label = "Advanced chevron")
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(24.dp), color = colors.surface, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))) {
            Surface(onClick = { open = !open }, color = Color.Transparent) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Outlined.Tune, null, Modifier.size(20.dp), tint = colors.primary)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_chat_advanced), style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold)
                        val changed = vm.settings.changes(model)
                        val seed = vm.seed.ifEmpty { stringResource(R.string.image_studio_random) }
                        Text((if (changed == 0) stringResource(R.string.studio_defaults_on) else pluralStringResource(R.plurals.studio_changed, changed, changed)) +
                            " · " + stringResource(R.string.image_gallery_seed) + ": " + seed, style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                    }
                    Icon(Icons.Outlined.ExpandMore, null, Modifier.rotate(rotation))
                }
            }
            AnimatedVisibility(open, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    OutlinedTextField(
                        value = vm.seed, onValueChange = vm::updateSeed, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        label = { Text(stringResource(R.string.image_gallery_seed)) },
                        placeholder = { Text(stringResource(R.string.image_studio_random)) },
                        supportingText = { Text(stringResource(if (seedValid) R.string.image_studio_seed_help
                            else R.string.image_studio_invalid_seed)) },
                        isError = !seedValid, shape = RoundedCornerShape(16.dp),
                        trailingIcon = {
                            IconButton(onClick = vm::randomize) {
                                Icon(Icons.Outlined.Shuffle, stringResource(R.string.image_studio_shuffle))
                            }
                        },
                    )
                    AnimatedVisibility(vm.seed.isNotEmpty()) {
                        TextButton(onClick = { vm.updateSeed("") }) { Text(stringResource(R.string.image_studio_random)) }
                    }
                    Spacer(Modifier.height(12.dp))
                    StudioAdvancedSettings(vm, model)
                }
            }
        }
    }
}

/** All pictures of one run; tapping one shows it below. */
@Composable
private fun StudioResultStrip(vm: ImageGenerationViewModel, ids: List<String>, selected: String, onSelect: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        itemsIndexed(ids, key = { _, id -> id }) { index, id ->
            val image by remember(id) { vm.observeImage(id) }.collectAsStateWithLifecycle(null)
            val name = stringResource(R.string.studio_picture_of, index + 1, ids.size)
            Surface(
                onClick = { onSelect(id) }, shape = RoundedCornerShape(18.dp),
                border = BorderStroke(if (id == selected) 3.dp else 1.dp,
                    if (id == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.size(76.dp).semantics {
                    this.selected = id == selected
                    contentDescription = name
                },
            ) { image?.let { GalleryArtwork(it, Modifier.fillMaxSize(), thumbnail = true) } }
        }
    }
}

private enum class PhoneSave { Idle, Saving, Saved, Failed }

@Composable
private fun ResultPanel(
    image: GeneratedImage,
    vm: ImageGenerationViewModel,
    model: ImageModelManifest,
    onUseInChat: (String) -> Unit,
    onSetAsBackground: ((String) -> Unit)?,
    wide: Boolean,
    fromChat: Boolean,
    stats: StudioState.Done?,
    onEditPrompt: () -> Unit,
    resultAdActive: Boolean,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    var shareError by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var decoded by remember { mutableStateOf(false) }
    var phone by remember(image.id) { mutableStateOf(PhoneSave.Idle) }
    val availability = studioResultActions(vm.busy || vm.recheckingStorage, sharing || phone == PhoneSave.Saving, decoded)
    val pop by animateFloatAsState(
        if (decoded) 1f else .94f,
        spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow),
        label = "Result pop",
    )
    val artwork: @Composable () -> Unit = {
        Box {
            GalleryArtwork(
                image = image,
                modifier = Modifier.fillMaxWidth()
                    .aspectRatio((image.request.width.toFloat() / image.request.height.coerceAtLeast(1)).coerceIn(.5f, 2f))
                    .graphicsLayer { scaleX = pop; scaleY = pop }
                    .clip(RoundedCornerShape(28.dp)),
                reveal = true,
                onDecoded = { decoded = it },
            )
            AnimatedVisibility(
                decoded,
                enter = fadeIn(tween(300, delayMillis = 220)) + slideInVertically(tween(300, delayMillis = 220)) { -it },
                modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
            ) {
                Surface(shape = RoundedCornerShape(50), color = colors.primary, contentColor = colors.onPrimary) {
                    Row(Modifier.padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Outlined.CheckCircle, null, Modifier.size(16.dp))
                        Text(stringResource(R.string.image_studio_saved), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
    val actions: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val renderedModel by androidx.compose.runtime.produceState<ImageModelManifest?>(
                    ImageModelCatalog.find(image.modelId), image.modelId,
                ) { value = runCatching { vm.manifest(image.modelId) }.getOrNull() }
                renderedModel?.let {
                    StudioPill(Icons.Outlined.AutoAwesome, studioModelDisplayName(it), emphasis = true)
                }
                StudioPill(Icons.Outlined.Timer, stringResource(R.string.image_studio_time, (stats?.elapsedMs ?: 0L) / 1000.0))
                stats?.battery?.let { StudioPill(Icons.Outlined.BatteryStd, stringResource(R.string.common_percent, it)) }
                stats?.thermal?.let { StudioPill(Icons.Outlined.Thermostat, stringResource(thermalLabelRes(it))) }
            }
            val attach: @Composable () -> Unit = {
                Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.padding(end = 8.dp).size(18.dp))
                Text(stringResource(R.string.image_gallery_chat), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (fromChat) {
                Button(enabled = availability.canUseArtwork, onClick = { onUseInChat(image.id) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { attach() }
            }
            // Equal halves when the labels fit; each takes the full width when a language needs it.
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                maxItemsInEachRow = 2,
            ) {
                val half = Modifier.weight(1f).heightIn(min = 52.dp)
                Button(
                    modifier = half,
                    enabled = availability.canUseArtwork && phone != PhoneSave.Saved,
                    onClick = {
                        phone = PhoneSave.Saving
                        scope.launch {
                            phone = try {
                                vm.saveToPhone(image.id)
                                PhoneSave.Saved
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                PhoneSave.Failed
                            }
                        }
                    },
                ) {
                    AnimatedContent(
                        targetState = phone,
                        transitionSpec = { (fadeIn() + scaleIn(initialScale = .8f)) togetherWith fadeOut() },
                        label = "Save to phone",
                    ) { save ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            when (save) {
                                PhoneSave.Saving -> CircularProgressIndicator(Modifier.padding(end = 8.dp).size(18.dp), strokeWidth = 2.dp)
                                PhoneSave.Saved -> Icon(Icons.Outlined.Check, null, Modifier.padding(end = 8.dp).size(18.dp))
                                else -> Icon(Icons.Outlined.Download, null, Modifier.padding(end = 8.dp).size(18.dp))
                            }
                            Text(stringResource(R.string.image_result_save), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                FilledTonalButton(modifier = half, enabled = availability.canUseArtwork, onClick = {
                    sharing = true
                    scope.launch {
                        try {
                            val uri = vm.shareUri(image.id)
                            if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                shareGeneratedImage(context, uri)
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            shareError = true
                        } finally {
                            sharing = false
                        }
                    }
                }) {
                    Icon(Icons.Outlined.Share, null, Modifier.padding(end = 8.dp).size(18.dp))
                    Text(stringResource(R.string.image_gallery_share), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalButton(modifier = half, enabled = availability.canUseRecipe, onClick = { vm.tryAgain(model) }) {
                    Icon(Icons.Outlined.Refresh, null, Modifier.padding(end = 8.dp).size(18.dp))
                    Text(stringResource(R.string.image_result_try_again), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(modifier = half, enabled = availability.canUseRecipe, onClick = onEditPrompt) {
                    Icon(Icons.Outlined.Edit, null, Modifier.padding(end = 8.dp).size(18.dp))
                    Text(stringResource(R.string.image_result_edit), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (model.supportsStartImage) {
                    OutlinedButton(modifier = half, enabled = availability.canUseArtwork, onClick = {
                        vm.changePicture(image.id)
                        onEditPrompt()
                    }) {
                        Icon(Icons.Outlined.AutoFixHigh, null, Modifier.padding(end = 8.dp).size(18.dp))
                        Text(stringResource(R.string.studio_change_result), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (!fromChat) {
                    OutlinedButton(modifier = half, enabled = availability.canUseArtwork, onClick = { onUseInChat(image.id) }) {
                        attach()
                    }
                }
                if (onSetAsBackground != null) {
                    OutlinedButton(modifier = half, enabled = availability.canUseArtwork, onClick = { onSetAsBackground(image.id) }) {
                        Icon(Icons.Outlined.Wallpaper, null, Modifier.padding(end = 8.dp).size(18.dp))
                        Text(stringResource(R.string.image_gallery_wallpaper), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (decoded) ImageReportButton(modelId = image.modelId)
            AnimatedVisibility(phone == PhoneSave.Saved, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.CheckCircle, null, Modifier.size(16.dp), tint = colors.primary)
                    Text(stringResource(R.string.image_result_saved, stringResource(R.string.image_saved_album)),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodySmall, color = colors.primary)
                }
            }
            AnimatedVisibility(phone == PhoneSave.Failed) { StudioMessage(R.string.image_result_save_failed, true) }
            AnimatedVisibility(shareError) { StudioMessage(R.string.image_gallery_share_failed, true) }
        }
    }
    Column {
        Surface(shape = RoundedCornerShape(32.dp), color = colors.surface) {
            if (wide) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.weight(1f)) { artwork() }
                    Box(Modifier.weight(1f).padding(vertical = 4.dp)) { actions() }
                }
            } else {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    artwork()
                    Box(Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) { actions() }
                }
            }
        }
        NativeAdSlot(
            AdPlacement.ImageResult,
            eligible = resultAdActive && availability.canUseArtwork,
            verticalSpacing = 36.dp,
        )
    }
}

/** Keeps the last real value so an exit animation never shows empty content. */
@Composable
private fun <T : Any> rememberLastNonNull(value: T?): T? {
    val holder = remember { mutableStateOf(value) }
    if (value != null) holder.value = value
    return holder.value
}

@Composable
private fun StudioRunStats(done: StudioState.Done) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StudioPill(Icons.Outlined.Timer, stringResource(R.string.image_studio_time, done.elapsedMs / 1000.0))
        done.battery?.let { StudioPill(Icons.Outlined.BatteryStd, stringResource(R.string.common_percent, it)) }
        done.thermal?.let { StudioPill(Icons.Outlined.Thermostat, stringResource(thermalLabelRes(it))) }
    }
}

private fun studioPhaseTitle(phase: StudioPhase) = when (phase) {
    StudioPhase.LOADING -> R.string.benchmark_loading_title
    StudioPhase.GENERATING -> R.string.image_studio_running
    StudioPhase.CHECKING -> R.string.image_studio_checking
    StudioPhase.CANCELLING -> R.string.image_studio_stopping
    StudioPhase.SAVING -> R.string.image_studio_saving
}

@Composable
private fun StudioFailureRecap(attempt: StudioFailureContext, vm: ImageGenerationViewModel) {
    val resolved by androidx.compose.runtime.produceState<ImageModelManifest?>(
        ImageModelCatalog.find(attempt.modelId), attempt.modelId,
    ) { value = runCatching { vm.manifest(attempt.modelId) }.getOrNull() }
    val model = resolved ?: return
    Text(
        stringResource(R.string.image_studio_last_attempt, studioModelDisplayName(model),
            stringResource(studioPhaseTitle(attempt.phase))),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun StudioStorageActions(onOpenStorage: (() -> Unit)?, onRecheck: () -> Unit, enabled: Boolean) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onOpenStorage != null) {
            FilledTonalButton(onClick = onOpenStorage, enabled = enabled) { Text(stringResource(R.string.storage_manage)) }
        }
        TextButton(onClick = onRecheck, enabled = enabled) { Text(stringResource(R.string.image_studio_recheck_storage)) }
    }
}

@Composable
internal fun StudioMessage(message: Int, isError: Boolean = false) {
    val c = MaterialTheme.colorScheme
    Surface(
        color = if (isError) c.errorContainer else c.secondaryContainer,
        contentColor = if (isError) c.onErrorContainer else c.onSecondaryContainer,
        shape = RoundedCornerShape(20.dp),
    ) {
        Text(stringResource(message), Modifier.fillMaxWidth().padding(16.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun StudioRuntimeMessage(blocker: ImageRuntimeAccess, enabled: Boolean, onRelease: () -> Unit) {
    Column {
        val message = when (blocker) {
            ImageRuntimeAccess.CACHED_TEXT_MODEL -> R.string.image_studio_release_idle_body
            ImageRuntimeAccess.CHAT -> R.string.image_studio_close_chat
            ImageRuntimeAccess.SERVER -> R.string.image_studio_stop_server
            ImageRuntimeAccess.BUSY -> R.string.image_studio_busy
            ImageRuntimeAccess.AVAILABLE -> return
        }
        StudioMessage(message, true)
        if (blocker == ImageRuntimeAccess.CACHED_TEXT_MODEL) {
            TextButton(onClick = onRelease, enabled = enabled) {
                Text(stringResource(R.string.image_studio_release_idle))
            }
        }
    }
}

internal fun studioErrorText(error: StudioError) = when (error) {
    StudioError.LOW_RAM -> R.string.image_studio_memory
    StudioError.STORAGE -> R.string.error_storage
    StudioError.FILE -> R.string.image_studio_wrong_file
    StudioError.MODEL -> R.string.image_studio_model_error
    StudioError.BUSY -> R.string.image_studio_busy
    StudioError.SERVER_SHARING -> R.string.image_studio_stop_server
    StudioError.BACKEND -> R.string.image_studio_unavailable
    StudioError.HOT -> R.string.home_advisory_thermal_hot
    StudioError.SHARE -> R.string.image_gallery_share_failed
    StudioError.MISSING -> R.string.image_gallery_missing
    StudioError.PROMPT -> R.string.image_studio_prompt_error
    StudioError.OUTPUT_BLOCKED -> R.string.image_studio_output_blocked
    StudioError.SAFETY_UNAVAILABLE -> R.string.image_studio_safety_unavailable
    StudioError.INVALID -> R.string.image_studio_invalid
    StudioError.START, StudioError.FAILED -> R.string.image_studio_failed
}

@Preview(name = "Drawing: dark, portrait", widthDp = 360, heightDp = 720)
@Composable
private fun StudioDrawingPreview() {
    TinyModelsTheme(themeMode = ThemeMode.DARK, appTheme = AppTheme.NIGHT_OWL, dynamicColor = false) {
        StudioPreviewSurface {
            StudioProgressStage(StudioState.Active("preview", System.nanoTime(), false, 8, 3, StudioPhase.GENERATING),
                prompt = "A lighthouse on a rocky cliff during a storm")
        }
    }
}

@Preview(name = "Styles: narrow and large text", widthDp = 320, heightDp = 400, fontScale = 1.3f)
@Composable
private fun StudioStylePreview() {
    TinyModelsTheme(themeMode = ThemeMode.LIGHT, appTheme = AppTheme.NORD, dynamicColor = false, fontScale = 1.3f) {
        StudioPreviewSurface { StudioStyleCard(StudioStyle.WATERCOLOR, {}) }
    }
}

@Composable
private fun StudioPreviewSurface(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}
