package com.ai.tinymodels.feature.models.downloaded

import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.TopAd
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.data.addons.AddOnState
import com.ai.tinymodels.feature.models.components.DownloadCancelDialog
import com.ai.tinymodels.feature.models.screens.DownloadedHeaderCard
import com.ai.tinymodels.feature.models.screens.DownloadedRow
import com.ai.tinymodels.feature.models.screens.DownloadedSection

/** Who made it and under which terms. */
private val Essential.origin: Triple<String, String, String>
    get() = when (this) {
        Essential.VOICES -> Triple("Supertone", "Supertonic 3", "OpenRAIL-M")
        Essential.SEARCH -> Triple("intfloat", "multilingual-e5-small", "MIT")
        Essential.IMAGE_CHECK -> Triple("Marqo", "nsfw-image-detection-384", "Apache 2.0")
        Essential.CHESS -> Triple("mlabonne", "LFM2.5-230M-Chess", "LFM Open License v1.0")
    }

/** What a helper model is for, what happens without it, and how to get or delete it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EssentialDetailScreen(
    which: Essential, onBack: (() -> Unit)?, onOpenFeature: (Essential) -> Unit, viewModel: ModelUseViewModel = hiltViewModel()
) {
    val state by remember(which) { viewModel.state(which) }.collectAsStateWithLifecycle(null)
    var deleting by rememberSaveable(which) { mutableStateOf(false) }
    var dropping by rememberSaveable(which) { mutableStateOf(false) }
    val look = which.look
    val name = stringResource(look.name)
    val ready = state == AddOnState.Ready
    val size = Formatters.formatBytes(which.bytes, LocalResources.current)
    Scaffold(
        contentWindowInsets = if (onBack == null) WindowInsets(0) else WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.library_essential_model)) },
                navigationIcon = { onBack?.let { IconButton(it) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) } } },
                actions = { if (ready) IconButton({ deleting = true }) { Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.downloaded_detail_delete)) } },
                windowInsets = if (onBack == null) WindowInsets(0) else WindowInsets.systemBars.union(WindowInsets.displayCutout)
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            DetailPage { part ->
                when (part) {
                    DetailPart.HEAD -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        DownloadedHeaderCard(name, which.origin.first, { GlyphTile(look.icon, look.tone, 64.dp) }) {
                            if (ready) LibraryTag(Icons.Filled.Check, stringResource(R.string.server_ability_ready), Tone.SECONDARY)
                            LibraryTag(look.icon, stringResource(R.string.library_used_by, stringResource(look.feature)), Tone.PLAIN)
                        }
                        val now = state
                        val transfer = now?.let { EssentialModel(which, it).asTransfer() }
                        when {
                            now == null -> Unit
                            ready -> Button({ onOpenFeature(which) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                                Icon(look.icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(10.dp)); Text(stringResource(look.feature))
                            }
                            transfer != null -> TransferCard(transfer, { viewModel.pause(which) }, { viewModel.download(which) }, { dropping = true }, { viewModel.download(which) })
                            else -> Button({ viewModel.download(which) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                                Icon(Icons.Filled.Download, null, Modifier.size(20.dp)); Spacer(Modifier.width(10.dp)); Text(stringResource(R.string.downloads_button_with_size, size))
                            }
                        }
                    }
                    DetailPart.FIT -> Words(R.string.library_what_it_does, look.about)
                    DetailPart.USE -> Words(R.string.library_without_it, look.without)
                    DetailPart.AD -> TopAd(AdPlacement.EssentialModel)
                    DetailPart.SOURCE -> Unit
                    DetailPart.INFO -> DownloadedSection(stringResource(R.string.downloaded_detail_info)) {
                        DownloadedRow(stringResource(R.string.library_fact_size), size)
                        DownloadedRow(stringResource(R.string.library_fact_files), "${which.addOn?.files?.size ?: 1}")
                        DownloadedRow(stringResource(R.string.downloaded_detail_source), which.origin.second)
                        DownloadedRow(stringResource(R.string.model_details_license), which.origin.third, divider = false)
                        // Its terms ask to tell this wherever the voices are offered.
                        if (which == Essential.VOICES) Text(stringResource(R.string.voice_natural_licence), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (deleting) DeleteModelDialog(name, stringResource(R.string.library_delete_frees, size) + " " + stringResource(look.without), { deleting = false }) {
        deleting = false; viewModel.remove(which)
    }
    if (dropping) DownloadCancelDialog({ dropping = false }) { dropping = false; viewModel.discard(which) }
}

@Composable
private fun Words(title: Int, text: Int) = DownloadedSection(stringResource(title)) {
    Text(stringResource(text), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
