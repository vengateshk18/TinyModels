package com.ai.tinymodels.feature.documents

import androidx.compose.foundation.layout.Column
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.TopAd
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.data.addons.AddOnState

/** Every document the app has read. Tapping one starts a chat about it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DocumentsScreen(onBack: () -> Unit, onAsk: (String) -> Unit, viewModel: DocumentsViewModel = hiltViewModel()) {
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val model by viewModel.searchModel.collectAsStateWithLifecycle()
    val reading by viewModel.reading.collectAsStateWithLifecycle()
    val problem by viewModel.problem.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::add) }
    LaunchedEffect(problem) {
        problem?.let {
            snackbar.showSnackbar(resources.getString(it.message))
            viewModel.problemShown()
        }
    }
    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.documents_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) }
                }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            val shown = documents
            if (shown == null) {
                CircularProgressIndicator(Modifier.padding(48.dp))
                return@Box
            }
            LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                // In the first item, so a missing ad leaves no gap.
                item("add") {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        TopAd(AdPlacement.Documents, gap = 16.dp)
                        if (shown.isEmpty()) DocumentsIntro(Modifier.padding(top = 8.dp, bottom = 24.dp))
                        AddFileButton(reading, { pick.launch(arrayOf("*/*")) })
                    }
                }
                model?.takeIf { shown.isNotEmpty() }?.let { item("model") {
                    SearchModelCard(it, { viewModel.download() }, viewModel::cancelDownload, onDiscard = viewModel::discardDownload)
                } }
                items(shown, key = { it.id }) { document ->
                    DocumentRow(document, Modifier.animateItem(), learning = model == AddOnState.Ready, onClick = { onAsk(document.id) }) {
                        Icon(Icons.AutoMirrored.Filled.Chat, stringResource(R.string.documents_ask), Modifier.padding(8.dp),
                            tint = MaterialTheme.colorScheme.primary)
                        IconButton({ deleting = document.id }) {
                            Icon(Icons.Filled.DeleteOutline, stringResource(R.string.documents_delete))
                        }
                    }
                }
            }
        }
    }
    documents?.firstOrNull { it.id == deleting }?.let { document ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.documents_delete)) },
            text = { Text(stringResource(R.string.documents_delete_body, document.name)) },
            confirmButton = {
                TextButton({
                    deleting = null
                    viewModel.delete(document.id)
                }) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}
