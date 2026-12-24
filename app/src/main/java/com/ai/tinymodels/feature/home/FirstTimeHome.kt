package com.ai.tinymodels.feature.home

import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.imagegen.ImageModelDownloadChoice
import com.ai.tinymodels.core.imagegen.ImageModelSpeed
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.core.ui.tiny.LocalTinyLook
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.domain.usecase.model.DownloadState
import com.ai.tinymodels.domain.usecase.model.DownloadStatus
import com.ai.tinymodels.domain.usecase.model.asActiveDownload
import com.ai.tinymodels.feature.daily.DailyChallengeCard
import com.ai.tinymodels.feature.home.model.HomeUiState
import com.ai.tinymodels.feature.home.model.RecommendedModel
import com.ai.tinymodels.feature.imagegen.ImageDeviceSnapshot
import com.ai.tinymodels.feature.imagegen.ImageDownloadConsentSheet
import com.ai.tinymodels.feature.imagegen.speedLabel
import com.ai.tinymodels.feature.imagegen.studioModelDisplayName
import com.ai.tinymodels.feature.models.components.DownloadActions
import com.ai.tinymodels.feature.models.components.DownloadCancelDialog
import com.ai.tinymodels.feature.models.components.DownloadProgressLine

/** What a text or an image model can do from here. */
private class PickActions(
    val download: () -> Unit, val pause: () -> Unit, val resume: () -> Unit, val cancel: () -> Unit,
    val openPage: (() -> Unit)? = null, val openSettings: (() -> Unit)? = null, val use: (() -> Unit)? = null
)

/** Shown until the first text model is here: what the phone can do, then one model to start with. */
@Composable
internal fun FirstTimeHome(
    state: HomeUiState.FirstTime,
    downloadModel: RecommendedModel?,
    download: DownloadState?,
    onDownload: (RecommendedModel) -> Unit,
    onPauseDownload: (RecommendedModel) -> Unit,
    onResumeDownload: (RecommendedModel) -> Unit,
    onCancelDownload: (RecommendedModel) -> Unit,
    onOpenModelPage: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onBrowseModels: () -> Unit,
    onImportModel: () -> Unit,
    modifier: Modifier = Modifier,
    onCreateImage: (() -> Unit)? = null,
    onBrowseImageModels: (() -> Unit)? = null,
    onOpenChallenge: () -> Unit = {},
    onOpenPaper: (String) -> Unit = {},
    onOpenTiny: () -> Unit = {}
) {
    var images by rememberSaveable { mutableStateOf(false) }
    val showImages = images && onCreateImage != null
    val stage = remember { TinyStage() }
    CompositionLocalProvider(LocalTinyStage provides stage) {
        BoxWithConstraints(modifier.tinyStage(stage)) {
            val wide = homeColumnCount(maxWidth.value, LocalDensity.current.fontScale) > 1
            val device: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.home_setup_title),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        stringResource(R.string.home_setup_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                CapabilityCard(state.device, state.freeStorageBytes)
            }
            val links: @Composable () -> Unit = {
                SetupLinks(if (showImages) onBrowseImageModels ?: onBrowseModels else onBrowseModels, onImportModel)
            }
            val models: @Composable () -> Unit = {
                if (onCreateImage != null) ModelKindSwitch(showImages, { images = it })
                if (showImages) ImageSetup(onCreateImage, between = { if (!wide) links() })
                else TextSetup(
                    state, downloadModel, download, onDownload, onPauseDownload, onResumeDownload, onCancelDownload,
                    onOpenModelPage, onOpenSettings, between = { if (!wide) links() }
                )
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
                if (wide) Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) { device(); links(); NoModelNeeded(onOpenChallenge, onOpenPaper, onOpenTiny) }
                    Column(Modifier.weight(1.08f), verticalArrangement = Arrangement.spacedBy(14.dp)) { models() }
                } else Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { device(); models() }
            }
        }
    }
}

/** Text models on one side, image models on the other. */
@Composable
internal fun ModelKindSwitch(
    images: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier,
    @StringRes textRes: Int = R.string.home_kind_text, @StringRes imageRes: Int = R.string.home_kind_image
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    val place by animateFloatAsState(if (images) 1f else 0f, spring(.75f, 500f), label = "Chosen kind of model")
    Box(modifier.fillMaxWidth().background(colors.surfaceContainerHighest, shape).padding(4.dp)) {
        // Mirrors by itself in right-to-left languages, because it is a normal row with a sliding weight.
        Row(Modifier.matchParentSize()) {
            if (place > .001f) Box(Modifier.weight(place.coerceAtLeast(.001f)))
            Box(Modifier.weight(1f).fillMaxHeight().background(colors.primary, RoundedCornerShape(20.dp)))
            if (place < .999f) Box(Modifier.weight((1f - place).coerceAtLeast(.001f)))
        }
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            for (kind in listOf(false, true)) {
                val chosen = kind == images
                val ink by animateColorAsState(if (chosen) colors.onPrimary else colors.onSurfaceVariant, label = "Switch text")
                Row(
                    Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(20.dp))
                        .selectable(chosen, role = Role.Tab) { onChange(kind) }.padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(if (kind) Icons.Filled.Image else Icons.Filled.ChatBubble, null, Modifier.size(18.dp), tint = ink)
                    Text(
                        stringResource(if (kind) imageRes else textRes), Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = ink
                    )
                }
            }
        }
    }
}

@Composable
private fun TextSetup(
    state: HomeUiState.FirstTime,
    downloadModel: RecommendedModel?,
    download: DownloadState?,
    onDownload: (RecommendedModel) -> Unit,
    onPauseDownload: (RecommendedModel) -> Unit,
    onResumeDownload: (RecommendedModel) -> Unit,
    onCancelDownload: (RecommendedModel) -> Unit,
    onOpenModelPage: (String) -> Unit,
    onOpenSettings: () -> Unit,
    between: @Composable () -> Unit
) {
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = downloadModel ?: state.modelOptions.firstOrNull {
        it.model.modelId == selection && it.fit == ModelFit.FITS
    }?.model ?: state.recommended
    if (selected == null) NoFitCard(state.modelOptions.first().fit)
    else key(selected.modelId) {
        RecommendedCard(
            image = false,
            name = stringResource(selected.displayNameRes),
            kind = stringResource(if (selected.format == ModelFormat.GGUF) R.string.model_format_gguf else R.string.model_format_litertlm),
            sizeBytes = selected.sizeBytes,
            fileId = selected.modelId to selected.fileName,
            isRecommended = selected == state.recommended,
            download = download,
            canceling = downloadModel != null && download == null,
            actions = PickActions(
                { onDownload(selected) }, { onPauseDownload(selected) }, { onResumeDownload(selected) }, { onCancelDownload(selected) },
                openPage = { onOpenModelPage(selected.hfUrl) }, openSettings = onOpenSettings
            )
        )
    }
    between()
    CompareModels {
        state.modelOptions.forEach { option ->
            val recommended = option.model == state.recommended
            ModelLevelRow(
                name = stringResource(option.model.displayNameRes),
                tier = option.model.tier,
                sizeBytes = option.model.sizeBytes,
                note = stringResource(
                    when {
                        option.fit != ModelFit.FITS -> option.fit.labelRes
                        recommended -> R.string.home_setup_recommended
                        option.model == RecommendedModels.GEMMA_E4B -> R.string.home_setup_quality
                        else -> R.string.home_setup_fits_now
                    }
                ),
                fits = option.fit == ModelFit.FITS,
                recommended = recommended,
                selected = option.model == selected,
                enabled = downloadModel == null && option.fit == ModelFit.FITS,
                onSelect = { selection = option.model.modelId }
            )
        }
    }
}

@Composable
private fun ImageSetup(onCreateImage: () -> Unit, between: @Composable () -> Unit, viewModel: HomeImageViewModel = hiltViewModel()) {
    val models by viewModel.models.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val failed by viewModel.failed.collectAsStateWithLifecycle()
    ImageSetup(
        models, downloads, failed, viewModel::choice, viewModel::download, viewModel::pause, viewModel::cancel, viewModel::errorShown, onCreateImage, between
    )
}

@Composable
private fun ImageSetup(
    models: HomeImageModels?, downloads: HomeImageDownloads, failed: Boolean,
    choice: (String) -> ImageModelDownloadChoice?, onDownload: (ImageModelDownloadChoice) -> Unit, onPause: (String) -> Unit, onCancel: (String) -> Unit,
    onErrorShown: () -> Unit, onCreateImage: () -> Unit, between: @Composable () -> Unit
) {
    val resources = LocalContext.current.resources
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    var consent by rememberSaveable { mutableStateOf<String?>(null) }
    var accepted by rememberSaveable { mutableStateOf<String?>(null) }
    if (models == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        between()
        return
    }
    val selected = models.options.firstOrNull { it.manifest.id == downloads.activeId }
        ?: models.options.firstOrNull { it.manifest.id == selection && it.fit == ModelFit.FITS }
        ?: models.recommended
    if (selected == null) NoFitCard(models.options.first().fit)
    else key(selected.manifest.id) {
        val id = selected.manifest.id
        val state = downloads.of(id)
        val start: () -> Unit = {
            onErrorShown()
            if (accepted == id) choice(id)?.let(onDownload)
            else consent = id
        }
        RecommendedCard(
            image = true,
            name = studioModelDisplayName(selected.manifest),
            kind = stringResource(speedLabel(selected.speed)),
            sizeBytes = selected.sizeBytes,
            fileId = id to selected.manifest.files.first().name,
            isRecommended = selected == models.recommended,
            download = if (failed && state.status == DownloadStatus.IDLE) DownloadState(DownloadStatus.FAILED) else state,
            canceling = false,
            actions = PickActions(
                start, { onPause(id) }, start, { onErrorShown(); onCancel(id) }, use = onCreateImage
            )
        )
    }
    between()
    CompareModels {
        models.options.forEach { option ->
            val recommended = option == models.recommended
            ModelLevelRow(
                name = studioModelDisplayName(option.manifest),
                tier = option.tier,
                sizeBytes = option.sizeBytes,
                note = stringResource(
                    when {
                        option.installed -> R.string.image_models_installed
                        option.fit != ModelFit.FITS -> option.fit.labelRes
                        recommended -> R.string.home_setup_recommended
                        option.speed == ImageModelSpeed.MODERATE -> R.string.home_setup_fits_now
                        else -> speedLabel(option.speed)
                    }
                ),
                fits = option.fit == ModelFit.FITS,
                recommended = recommended,
                selected = option == selected,
                enabled = downloads.activeId == null && option.fit == ModelFit.FITS,
                onSelect = { selection = option.manifest.id }
            )
        }
    }
    consent?.let(choice)?.let { terms ->
        ImageDownloadConsentSheet(
            terms, Formatters.formatBytes(terms.manifest.files.sumOf { it.sizeBytes }, resources), onDismiss = { consent = null }
        ) {
            consent = null
            accepted = terms.manifest.id
            onDownload(terms)
        }
    }
}

/** Fills the side beside the models on wide screens with what works before the first download. */
@Composable
private fun NoModelNeeded(onOpenChallenge: () -> Unit, onOpenPaper: (String) -> Unit, onOpenTiny: () -> Unit) {
    val title = @Composable {
        Text(stringResource(R.string.home_no_download_needed), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    }
    val challenge = @Composable { DailyChallengeCard(onOpen = onOpenChallenge) }
    if (LocalTinyLook.current.onHome) PeekOver("puzzle", TinyMood.CURIOUS, atStart = false, beside = title, card = challenge)
    else {
        title()
        challenge()
    }
    // Hidden until there is a paper, so what follows must work without a connection.
    TodayPaperCard(onOpen = onOpenPaper)
    Card(
        onOpenTiny, Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Checkroom, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(stringResource(R.string.tiny_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.tiny_subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Two plain rows in one card. */
@Composable
private fun SetupLinks(onBrowse: () -> Unit, onImport: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)
    ) {
        SetupLink(Icons.Filled.GridView, colors.secondary, R.string.home_browse_all_models, onBrowse)
        HorizontalDivider(Modifier.padding(start = 58.dp, end = 16.dp), color = colors.outlineVariant.copy(alpha = .5f))
        SetupLink(Icons.Filled.UploadFile, colors.tertiary, R.string.home_quick_import, onImport)
    }
}

@Composable
private fun SetupLink(icon: ImageVector, tint: Color, @StringRes label: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(17.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(23.dp), tint = tint)
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CompareModels(rows: @Composable () -> Unit) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.home_setup_compare),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        rows()
    }
}

@Composable
private fun ModelLevelRow(
    name: String, tier: HomeTier, sizeBytes: Long, note: String,
    fits: Boolean, recommended: Boolean, selected: Boolean, enabled: Boolean, onSelect: () -> Unit
) {
    val resources = LocalContext.current.resources
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    val fill by animateColorAsState(if (selected) colors.primaryContainer else colors.surfaceContainer, label = "Row")
    val ink = if (selected) colors.onPrimaryContainer else colors.onSurface
    val quiet = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().heightIn(min = 76.dp).clip(shape).background(fill)
            .border(1.5.dp, if (selected) colors.primary else Color.Transparent, shape)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        LevelBars(tier, fits)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ink)
            Text(
                stringResource(R.string.home_level_size, stringResource(tier.labelRes), Formatters.formatBytes(sizeBytes, resources)),
                style = MaterialTheme.typography.bodySmall, color = quiet
            )
            Text(
                note, style = MaterialTheme.typography.labelSmall,
                color = if (recommended) colors.onSecondaryContainer else colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
                    .background(if (recommended) colors.secondaryContainer else colors.surfaceContainerHighest, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        Icon(
            when {
                selected -> Icons.Filled.CheckCircle
                !fits -> Icons.Filled.Lock
                else -> Icons.Filled.RadioButtonUnchecked
            },
            null, Modifier.size(21.dp), tint = if (selected) colors.primary else colors.onSurfaceVariant
        )
    }
}

/** One, two or three bars that grow when the row appears. The text beside them says the same. */
@Composable
private fun LevelBars(tier: HomeTier, fits: Boolean) {
    val colors = MaterialTheme.colorScheme
    var shown by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { shown = true }
    val grown by animateFloatAsState(if (shown) 1f else 0f, spring(.6f, 200f), label = "Level")
    val on = if (fits) colors.primary else colors.outline
    val off = colors.outlineVariant
    Canvas(Modifier.size(42.dp).background(colors.surfaceContainerHighest, RoundedCornerShape(13.dp)).padding(horizontal = 9.dp, vertical = 10.dp)) {
        val bar = size.width * .24f
        val gap = (size.width - 3 * bar) / 2
        for (index in 0..2) {
            val height = size.height * (.5f + .25f * index) * (if (index <= tier.ordinal) .35f + .65f * grown else 1f)
            drawRoundRect(
                if (index <= tier.ordinal) on else off, Offset(index * (bar + gap), size.height - height), Size(bar, height), CornerRadius(bar / 2)
            )
        }
    }
}

@Composable
private fun NoFitCard(fit: ModelFit) {
    val colors = MaterialTheme.colorScheme
    Card(colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(stringResource(R.string.home_no_recommendation_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(fit.labelRes),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@get:StringRes
private val ModelFit.labelRes: Int
    get() = when (this) {
        ModelFit.FITS -> R.string.home_setup_fits
        ModelFit.NEEDS_RAM -> R.string.home_setup_needs_ram
        ModelFit.NEEDS_STORAGE -> R.string.home_setup_needs_storage
        ModelFit.NEEDS_RAM_AND_STORAGE -> R.string.home_setup_needs_both
        ModelFit.NEEDS_EXCELLENT_DEVICE -> R.string.home_setup_needs_excellent
    }

/** The one model to start with. Tiny stands beside the words, never on them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecommendedCard(
    image: Boolean,
    name: String,
    kind: String,
    sizeBytes: Long,
    fileId: Pair<String, String>,
    isRecommended: Boolean,
    download: DownloadState?,
    canceling: Boolean,
    actions: PickActions
) {
    val resources = LocalContext.current.resources
    val colors = MaterialTheme.colorScheme
    val state = download ?: DownloadState()
    var askCancel by remember { mutableStateOf(false) }
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)
    ) {
        Column(Modifier.padding(16.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        stringResource(
                            when {
                                canceling || state.status != DownloadStatus.IDLE && state.status != DownloadStatus.COMPLETED -> R.string.home_setup_download_title
                                isRecommended -> R.string.home_recommended_title
                                else -> R.string.home_setup_selected
                            }
                        ),
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = colors.primary
                    )
                    Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(R.string.home_setup_model_meta, Formatters.formatBytes(sizeBytes, resources), kind),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
                    )
                    if (!canceling && state.status == DownloadStatus.IDLE) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.CheckCircle, null, Modifier.size(16.dp), tint = colors.primary)
                        Text(stringResource(R.string.home_setup_fits), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
                if (LocalTinyLook.current.onHome) Crossfade(image, label = "Tiny beside the model") { StageTiny("pick", pickMood(it, state.status), Modifier.size(104.dp)) }
            }
            when {
                canceling -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(stringResource(R.string.home_setup_canceling), style = MaterialTheme.typography.bodySmall)
                }
                state.status == DownloadStatus.IDLE -> Button(actions.download, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Download, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.home_download_button, Formatters.formatBytes(sizeBytes, resources)), Modifier.padding(start = 8.dp))
                }
                state.status == DownloadStatus.COMPLETED && actions.use != null -> Button(actions.use, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.AutoAwesome, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.image_entry_studio), Modifier.padding(start = 8.dp))
                }
                // Home changes by itself a moment later.
                state.status == DownloadStatus.COMPLETED ->
                    Text(stringResource(R.string.home_downloaded_opening), style = MaterialTheme.typography.bodyMedium, color = colors.primary)
                else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // The same line and buttons as in Downloads.
                    val row = state.asActiveDownload(fileId.first, fileId.second)
                    DownloadProgressLine(download = row, trackColor = colors.onSurface.copy(alpha = .16f), contentColor = colors.onSurface)
                    DownloadActions(download = row, onPause = actions.pause, onResume = actions.resume, onCancelRequest = { askCancel = true })
                    if (state.status == DownloadStatus.FAILED && (actions.openPage != null || actions.openSettings != null)) {
                        // A model behind a login never succeeds on retry, so offer the token instead.
                        val needsToken = state.error?.let { "401" in it || "403" in it } == true
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (needsToken && actions.openSettings != null) OutlinedButton(actions.openSettings) {
                                Icon(Icons.Filled.Settings, null, Modifier.size(16.dp))
                                Text(stringResource(R.string.home_add_token), Modifier.padding(start = 4.dp))
                            }
                            if (actions.openPage != null) OutlinedButton(actions.openPage) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp))
                                Text(stringResource(R.string.home_model_page), Modifier.padding(start = 4.dp))
                            }
                        }
                    }
                }
            }
        }
    }
    if (askCancel) DownloadCancelDialog(onDismiss = { askCancel = false }, onConfirm = { askCancel = false; actions.cancel() })
}

private fun previewPhone(level: AiCapability) = DeviceInfoState(
    totalRamMb = 11_600, availableRamMb = 6_300, availableRamForAiMb = 6_300, freeStorageMb = 65_000, usedStorageMb = 60_000, aiCapabilityLevel = level
)

@Preview(widthDp = 411, heightDp = 1500)
@Composable
internal fun FirstTimeTextPreview() = TinyModelsTheme(ThemeMode.DARK, AppTheme.DEFAULT, dynamicColor = false) {
    val phone = previewPhone(AiCapability.GOOD)
    val options = RecommendedModels.optionsForDevice(phone.aiCapabilityLevel, phone.availableRamForAiMb, 64L shl 30)
    androidx.compose.material3.Surface {
        FirstTimeHome(
            HomeUiState.FirstTime(phone, RecommendedModels.defaultModel(phone.aiCapabilityLevel, options), 64L shl 30, options),
            null, null, {}, {}, {}, {}, {}, {}, {}, {}, onCreateImage = {}
        )
    }
}

@Preview(widthDp = 411, heightDp = 1300)
@Composable
internal fun FirstTimeImagePreview() = TinyModelsTheme(ThemeMode.LIGHT, AppTheme.GITHUB, dynamicColor = false) {
    androidx.compose.material3.Surface {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CapabilityCard(previewPhone(AiCapability.EXCELLENT), 64L shl 30)
            ModelKindSwitch(true, {})
            ImageSetup(
                homeImageModels(ImageDeviceSnapshot(7_600, 4_000, 64L shl 30, true, false, 0), emptySet()), HomeImageDownloads(), false,
                { null }, {}, {}, {}, {}, {}, { SetupLinks({}, {}) }
            )
        }
    }
}
