package com.ai.tinymodels.feature.home

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.domain.model.modelFileDisplayName
import com.ai.tinymodels.feature.home.model.HomeUiState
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
    onResumeChat: (String) -> Unit = {},
    onNewChat: (String?) -> Unit = {},
    onManageModels: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onVoiceMode: () -> Unit = {},
    onWebSearchChat: (String?) -> Unit = {},
    /** Fired when the first real Home state (not [HomeUiState.Loading]) is shown. */
    onContentReady: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onHomeResumed() }
    val download by viewModel.recommendedDownload.collectAsStateWithLifecycle()
    val downloadModel by viewModel.downloadModel.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val res = context.resources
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
                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                Icons.Filled.Settings,
                                contentDescription = stringResource(R.string.settings_title)
                            )
                        }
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
                    modifier = Modifier.fillMaxSize().padding(padding)
                )
            }
        }

        if (showModelPicker && dashboard != null) {
            ModalBottomSheet(onDismissRequest = { showModelPicker = false }) {
                Text(
                    stringResource(R.string.home_choose_model),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                dashboard.models.forEach { model ->
                    ListItem(
                        headlineContent = { Text(model.displayName) },
                        supportingContent = {
                            Text(Formatters.formatBytes(model.sizeBytes, res))
                        },
                        leadingContent = {
                            ModelAvatarBadge(model.modelId, size = 36.dp, displayName = model.displayName)
                        },
                        modifier = Modifier.clickable {
                            showModelPicker = false
                            onNewChat(model.modelId)
                        }
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}
