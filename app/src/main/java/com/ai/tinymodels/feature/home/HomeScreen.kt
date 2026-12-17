package com.ai.tinymodels.feature.home

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.model.modelFileDisplayName
import com.ai.tinymodels.feature.chat.components.ModelFilePickerSheet
import com.ai.tinymodels.feature.home.model.HomeUiState
import com.ai.tinymodels.feature.models.components.ModelImportDialog
import java.util.Calendar

/**
 * Home tab. Two states:
 *  - FirstTime (no models): device capability, model recommendation and download.
 *  - Dashboard (≥1 model): last-used model launchpad, device stats, storage
 *    breakdown, usage stats, and a thermal advisory.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onBrowseModels: () -> Unit,
    onNewChatWithFile: (modelId: String, fileName: String) -> Unit,
    onResumeChat: (String) -> Unit = {},
    onNewChat: (String?) -> Unit = {},
    onManageModels: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onVoiceMode: () -> Unit = {},
    onWebSearchChat: (String?) -> Unit = {},
    onOpenPaper: (String) -> Unit = {},
    onOpenGames: () -> Unit = {},
    onCreateImage: (() -> Unit)? = null,
    /** Fired when the first real Home state (not [HomeUiState.Loading]) is shown. */
    onContentReady: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onHomeResumed() }
    val download by viewModel.recommendedDownload.collectAsStateWithLifecycle()
    val downloadModel by viewModel.downloadModel.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val importProgress by viewModel.importProgress.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var showModelPicker by remember { mutableStateOf(false) }

    // Let the launch splash know Home is settled, so it can fade out on a
    // fully-populated screen instead of a spinner.
    val contentReady = state !is HomeUiState.Loading
    LaunchedEffect(contentReady) {
        if (contentReady) onContentReady()
    }

    // Surface one-shot errors as snackbars.
    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.dismissError()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.importModel(it)
        }
    }

    val dashboard = state as? HomeUiState.Dashboard
    val greeting = if (dashboard != null) {
        stringResource(
            HomeGreetingPolicy.forHour(
                Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            ).labelRes
        )
    } else {
        null
    }
    val activeModelName = dashboard?.let { d ->
        d.models.firstOrNull { it.modelId == d.lastUsedModel?.modelId }?.displayName
            ?: d.lastUsedFileName?.modelFileDisplayName()
    }

    // Tab screen — the outer app Scaffold already consumed the bottom
    // navigation-bar inset. Request only Top + Horizontal.
    val safeTopHorizontal = WindowInsets.systemBars
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = safeTopHorizontal,
            topBar = {
                TopAppBar(
                    title = { Text(greeting ?: stringResource(R.string.app_name)) },
                    actions = {
                        if (dashboard != null) {
                            AssistChip(
                                onClick = { showModelPicker = true },
                                label = {
                                    Text(
                                        activeModelName ?: stringResource(R.string.home_your_model),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Memory,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier.widthIn(max = 170.dp)
                            )
                        }
                        com.ai.tinymodels.feature.settings.SettingsGearButton(onOpenSettings)
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { padding ->
            when (val s = state) {
                HomeUiState.Loading -> Box(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
                is HomeUiState.FirstTime -> FirstTimeHome(
                    state = s,
                    downloadModel = downloadModel,
                    download = download,
                    onDownload = { viewModel.downloadRecommended(it) },
                    onPauseDownload = { viewModel.pauseRecommendedDownload(it) },
                    onResumeDownload = { viewModel.resumeRecommendedDownload(it) },
                    onCancelDownload = { viewModel.cancelRecommendedDownload(it) },
                    onOpenModelPage = { url ->
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    },
                    onOpenSettings = onOpenSettings,
                    onBrowseModels = onBrowseModels,
                    onImportModel = { importLauncher.launch(arrayOf("*/*")) },
                    onCreateImage = onCreateImage,
                    modifier = Modifier.fillMaxSize().padding(padding)
                )
                is HomeUiState.Dashboard -> DashboardHome(
                    state = s,
                    onResumeChat = onResumeChat,
                    onNewChat = onNewChat,
                    onManageModels = onManageModels,
                    onVoiceMode = onVoiceMode,
                    onWebSearchChat = onWebSearchChat,
                    onOpenSettings = onOpenSettings,
                    modifier = Modifier.fillMaxSize().padding(padding),
                    onOpenPaper = onOpenPaper,
                    onOpenGames = onOpenGames,
                    onCreateImage = onCreateImage
                )
            }
        }

        importProgress?.let { ModelImportDialog(it) }

        if (showModelPicker && dashboard != null) {
            ModelFilePickerSheet(
                files = dashboard.modelPickerFiles,
                activeModelId = dashboard.lastUsedModel?.modelId,
                activeFileName = dashboard.lastUsedFileName,
                onSelect = { modelId, fileName ->
                    showModelPicker = false
                    onNewChatWithFile(modelId, fileName)
                },
                onDismiss = { showModelPicker = false }
            )
        }
    }
}
