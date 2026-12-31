package com.ai.tinymodels.feature.models

import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ads.TopAd
import com.ai.tinymodels.core.ads.AdPlacement
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.ai.tinymodels.feature.web.LocalLinkOpener
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.R
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.core.imagegen.ImageModelDownloadChoice
import com.ai.tinymodels.core.imagegen.ImageModelLicenseDocument
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.imagegen.ImageSafetyWeights
import com.ai.tinymodels.core.imagegen.requiredFreeBytes
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.components.PublisherLogo
import com.ai.tinymodels.data.imagegen.ImageModelDownloadPhase
import com.ai.tinymodels.data.imagegen.ImageModelDownloadStatus
import com.ai.tinymodels.data.imagegen.hub.HubImageDetails
import com.ai.tinymodels.data.imagegen.hub.HubImageFile
import com.ai.tinymodels.data.imagegen.hub.HubImageLicense
import com.ai.tinymodels.data.imagegen.hub.HubImageRejection
import com.ai.tinymodels.domain.usecase.model.FileSizeStatus
import com.ai.tinymodels.core.ui.components.ModelKind
import com.ai.tinymodels.core.ui.components.ModelKindChip
import com.ai.tinymodels.feature.imagegen.ImageConsentDocument
import com.ai.tinymodels.feature.imagegen.ImageDownloadConsentSheet
import com.ai.tinymodels.feature.imagegen.ImageModelFit
import com.ai.tinymodels.feature.imagegen.ImageModelFitPolicy
import com.ai.tinymodels.feature.imagegen.studioFileFit
import com.ai.tinymodels.feature.imagegen.studioFitText
import com.ai.tinymodels.feature.imagegen.studioModelFileState
import com.ai.tinymodels.feature.models.screens.ModelDownloadFileCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One downloadable file on the details page: its manifest plus how its license is accepted. */
private data class DetailFile(
    val manifest: ImageModelManifest,
    val hubFile: HubImageFile?,
    val choice: ImageModelDownloadChoice?,
)

/** Everything the details page shows, for a tested model or a Hugging Face repo alike. */
private data class ImageDetailInfo(
    val title: String,
    val publisher: String,
    val pageUrl: String?,
    val revision: String?,
    val licenseLabel: String?,
    val licenseDocuments: List<ImageModelLicenseDocument>,
    val files: List<DetailFile>,
    val downloads: Long?,
    val likes: Long?,
    val rejection: HubImageRejection?,
    /** More files from Hugging Face are still being checked. */
    val filesLoading: Boolean = false,
)

/** Details for a tested model (catalog id) or a Hugging Face repo ("repo:owner/name"). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImageBrowseModelDetailScreen(
    id: String,
    onBack: () -> Unit,
    onUse: (String) -> Unit,
    vm: ImageHubBrowseViewModel = hiltViewModel(),
) {
    val installed by vm.installed.collectAsStateWithLifecycle()
    val installedFailed by vm.installedFailed.collectAsStateWithLifecycle()
    val needsSafetyWeights by vm.needsSafetyWeights.collectAsStateWithLifecycle()
    val stats by vm.catalogStats.collectAsStateWithLifecycle()
    val device by vm.device.collectAsStateWithLifecycle()
    LaunchedEffect(vm) { vm.checkSafetyWeights() }
    val catalog = ImageModelCatalog.find(id)
    val hubId = id.takeIf { it.startsWith("repo:") && BuildConfig.IMAGE_HUB_BROWSE }?.removePrefix("repo:")
    var detail by remember(id) { mutableStateOf<Result<HubImageDetails>?>(null) }
    var reload by remember(id) { mutableIntStateOf(0) }
    LaunchedEffect(hubId, reload) {
        if (hubId != null) {
            detail = null
            detail = try {
                Result.success(vm.details(hubId))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
        }
    }
    val ram = device?.totalRamMb ?: vm.totalRamMb
    val hub = detail?.getOrNull()
    // A repo TinyModels already checked shows its pinned files at once (also offline);
    // any other compatible files in the same repo join them once Hugging Face answers.
    val tested = when {
        catalog != null -> listOf(catalog)
        hubId != null -> ImageModelCatalog.entries.filter { imageCatalogRepo(it).equals(hubId, ignoreCase = true) }
        else -> emptyList()
    }
    val choices = ImageModelCatalog.downloadChoices(vm.totalRamMb)
    val testedDigests = ImageModelCatalog.entries.flatMap { it.files }.mapTo(hashSetOf()) { it.sha256.lowercase() }
    val hubFiles = hub?.files.orEmpty()
        .filter { file -> file.manifest.files.none { it.sha256.lowercase() in testedDigests } }
        .map { DetailFile(it.manifest, it, null) }
    val info = when {
        tested.isNotEmpty() -> {
            val first = tested.first()
            val repo = imageCatalogRepo(first)
            val repoStats = repo?.let(stats::get)
            val testedChoices = tested.mapNotNull { manifest -> choices.firstOrNull { it.manifest.id == manifest.id } }
            ImageDetailInfo(
                title = if (tested.size == 1) stringResource(first.displayNameRes) else hub?.repo?.name ?: repo.orEmpty().substringAfter('/'),
                publisher = repo?.substringBefore('/').orEmpty(),
                pageUrl = repo?.let { "https://huggingface.co/$it" },
                revision = imageCatalogRevision(first),
                licenseLabel = testedChoices.firstOrNull()?.license?.documents?.joinToString(" + ") { it.name },
                licenseDocuments = testedChoices.firstOrNull()?.license?.documents.orEmpty(),
                files = tested.map { manifest -> DetailFile(manifest, null, choices.firstOrNull { it.manifest.id == manifest.id }) } + hubFiles,
                downloads = hub?.repo?.downloads ?: repoStats?.downloads,
                likes = hub?.repo?.likes ?: repoStats?.likes,
                rejection = null,
                filesLoading = hubId != null && detail == null,
            )
        }
        hub != null -> ImageDetailInfo(
            title = hub.repo.name,
            publisher = hub.repo.publisher,
            pageUrl = "https://huggingface.co/${hub.repo.id}",
            revision = hub.revision,
            licenseLabel = hub.licenseTag?.let(::imageLicenseLabel),
            licenseDocuments = emptyList(),
            files = hubFiles,
            downloads = hub.repo.downloads,
            likes = hub.repo.likes,
            rejection = hub.rejection,
        )
        else -> null
    }
    val links = LocalLinkOpener.current
    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.model_details_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
                actions = {
                    info?.pageUrl?.let { url ->
                        IconButton(onClick = { links.open(url) }) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.models_image_open_on_hub))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                installedFailed -> ImageBrowseLoadFailure(vm::observeInstalled)
                catalog == null && hubId == null -> Text(stringResource(R.string.image_studio_model_error))
                tested.isEmpty() && detail?.isFailure == true -> ImageBrowseLoadFailure { reload++ }
                info == null || installed == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                else -> {
                    if (needsSafetyWeights == true && info.files.isNotEmpty()) {
                        Text(stringResource(R.string.image_safety_download_body), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DetailContent(info, ram, installed.orEmpty(), vm, onUse) { url -> links.open(url) }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.DetailContent(
    info: ImageDetailInfo,
    ramMb: Int,
    installed: Set<String>,
    vm: ImageHubBrowseViewModel,
    onUse: (String) -> Unit,
    openUrl: (String) -> Unit,
) {
    val primary = info.files.firstOrNull()?.manifest
    val recommended = recommendedImageFile(info.files.map { it.manifest }, ramMb)
    var readLicense by rememberSaveable { mutableStateOf(false) }
    TopAd(AdPlacement.ImageModelDetail)
    HeaderCard(info)
    StatsCard(info.downloads, info.likes, info.files.size)
    DetailCard {
        CardTitle(R.string.model_details_about)
        primary?.let { manifest ->
            AboutRow(stringResource(R.string.models_image_detail_family), imageFamilyLabel(manifest.family))
            AboutRow(stringResource(R.string.models_image_detail_size), "${manifest.defaultWidth} × ${manifest.defaultHeight}")
            AboutRow(stringResource(R.string.models_image_detail_steps), manifest.defaultSteps.toString())
        }
        info.licenseLabel?.let { AboutRow(stringResource(R.string.model_details_license), it) }
        info.revision?.let { AboutRow(stringResource(R.string.model_details_revision), it.take(8), divider = false) }
        info.pageUrl?.let { url ->
            TextButton(onClick = { openUrl(url) }) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.models_image_view_on_hub))
            }
        }
    }
    DetailCard {
        CardTitle(R.string.model_details_files)
        if (info.files.isEmpty()) {
            Text(
                stringResource(rejectionText(info.rejection)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        } else {
            Text(stringResource(R.string.models_image_files_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            info.files.forEach { file ->
                key(file.manifest.id) {
                    BrowseDetailFile(vm, file, file.manifest.id in installed, file.manifest.id == recommended, onUse)
                }
            }
        }
        if (info.filesLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    info.licenseLabel?.let { label ->
        DetailCard {
            CardTitle(R.string.models_image_license_title)
            Text(stringResource(R.string.models_image_license_body, label), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (info.licenseDocuments.isNotEmpty() || info.files.any { it.hubFile != null }) {
                TextButton(onClick = { readLicense = true }) { Text(stringResource(R.string.models_image_license_read)) }
            }
        }
    }
    primary?.let { GenerationSettingsCard(it) }
    NativeAdSlot(AdPlacement.ImageModelDetail, verticalSpacing = 0.dp)
    if (readLicense) {
        val context = LocalContext.current
        val hubFile = info.files.firstNotNullOfOrNull { it.hubFile }
        LicenseTextDialog(info.licenseLabel.orEmpty(), onDismiss = { readLicense = false }) {
            if (hubFile != null) vm.license(hubFile).text
            else withContext(Dispatchers.IO) {
                info.licenseDocuments.joinToString("\n\n") { document ->
                    context.assets.open(document.assetPath).use { it.readBytes().decodeToString() }
                }
            }
        }
    }
}

private fun rejectionText(reason: HubImageRejection?): Int = when (reason) {
    HubImageRejection.LICENSE -> R.string.models_image_reject_license
    HubImageRejection.TOO_LARGE -> R.string.models_image_reject_too_large
    HubImageRejection.PARTS -> R.string.models_image_reject_parts
    HubImageRejection.UNSUPPORTED, null -> R.string.models_image_reject_unsupported
}

@Composable
private fun DetailCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun CardTitle(text: Int) {
    Text(stringResource(text), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeaderCard(info: ImageDetailInfo) {
    DetailCard {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            PublisherLogo(info.publisher, info.title, size = 56.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(info.title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(8.dp))
                    ImageFormatBadge()
                }
                if (info.publisher.isNotBlank()) {
                    Text(stringResource(R.string.models_by_author, info.publisher), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ModelKindChip(ModelKind.IMAGE)
                    info.files.map { imageFamilyLabel(it.manifest.family) }.distinct().forEach { ImageSpecChip(it) }
                }
            }
        }
    }
}

@Composable
private fun StatsCard(downloads: Long?, likes: Long?, files: Int) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 14.dp)) {
            val downloadsText = downloads?.let(Formatters::formatCount) ?: "—"
            val likesText = likes?.let(Formatters::formatCount) ?: "—"
            StatCell(Icons.Filled.FileDownload, downloadsText, stringResource(R.string.model_details_stat_downloads))
            VerticalDivider(Modifier.fillMaxHeight(), color = MaterialTheme.colorScheme.outlineVariant)
            StatCell(Icons.Outlined.FavoriteBorder, likesText, stringResource(R.string.model_details_stat_likes))
            VerticalDivider(Modifier.fillMaxHeight(), color = MaterialTheme.colorScheme.outlineVariant)
            StatCell(Icons.Outlined.Description, pluralStringResource(R.plurals.models_file_count, files, files), null)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.StatCell(icon: ImageVector, value: String, label: String?) {
    Row(
        Modifier.weight(1f).padding(horizontal = 8.dp)
            .clearAndSetSemantics { contentDescription = listOfNotNull(value, label).joinToString(" ") },
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
            label?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun AboutRow(label: String, value: String, divider: Boolean = true) {
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.widthIn(min = 120.dp).weight(0.45f), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, Modifier.weight(0.55f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
        if (divider) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    }
}

/** Sampler, steps and guidance the app will use; collapsed to a one-line summary by default. */
@Composable
private fun GenerationSettingsCard(manifest: ImageModelManifest) {
    var expanded by rememberSaveable(manifest.id) { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "settingsChevron")
    val sampler = imageSamplerLabel(manifest.defaultSampler)
    val steps = pluralStringResource(R.plurals.models_image_steps, manifest.defaultSteps, manifest.defaultSteps)
    val cfg = stringResource(R.string.models_image_settings_cfg, imageGuidanceLabel(manifest.defaultGuidance))
    val summary = listOf(sampler, steps, cfg).joinToString(" · ")
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics { stateDescription = summary }
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Tune, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.models_image_settings_title), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Filled.ExpandMore, null, Modifier.rotate(rotation))
        }
        AnimatedVisibility(expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                AboutRow(stringResource(R.string.models_image_settings_sampler), sampler)
                AboutRow(
                    stringResource(R.string.models_image_settings_steps),
                    if (manifest.minSteps == manifest.maxSteps) manifest.defaultSteps.toString()
                    else stringResource(R.string.models_image_settings_steps_value,
                        manifest.defaultSteps, manifest.minSteps, manifest.maxSteps),
                )
                AboutRow(stringResource(R.string.models_image_settings_guidance), imageGuidanceLabel(manifest.defaultGuidance))
                AboutRow(stringResource(R.string.models_image_detail_size), "${manifest.defaultWidth} × ${manifest.defaultHeight}",
                    divider = false)
                Text(stringResource(R.string.models_image_settings_hint), Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun LicenseTextDialog(title: String, onDismiss: () -> Unit, load: suspend () -> String) {
    var text by remember { mutableStateOf<Result<String>?>(null) }
    LaunchedEffect(Unit) {
        text = try {
            Result.success(load())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            val loaded = text
            when {
                loaded == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                loaded.isFailure -> Text(stringResource(R.string.image_downloads_load_failed), color = MaterialTheme.colorScheme.error)
                else -> Box(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(loaded.getOrThrow(), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) } },
    )
}

/** One file with its download state, reusing the chat model file card so both screens behave alike. */
@Composable
private fun BrowseDetailFile(
    vm: ImageHubBrowseViewModel,
    detail: DetailFile,
    installed: Boolean,
    recommended: Boolean,
    onUse: (String) -> Unit,
) {
    val manifest = detail.manifest
    val hubFile = detail.hubFile
    val choice = detail.choice
    val id = manifest.id
    val file = manifest.files.singleOrNull() ?: return
    val device by vm.device.collectAsStateWithLifecycle()
    val needsSafetyWeights by vm.needsSafetyWeights.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var retry by remember(id) { mutableIntStateOf(0) }
    var confirm by remember(id) { mutableStateOf(false) }
    var discard by remember(id) { mutableStateOf(false) }
    var failed by remember(id) { mutableStateOf(false) }
    var busy by remember(id) { mutableStateOf(false) }
    val operate: (suspend () -> Unit) -> Unit = { action ->
        if (!busy) {
            busy = true
            failed = false
            scope.launch {
                try { action() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { failed = true }
                finally { busy = false }
            }
        }
    }
    val transfer by key(retry) {
        remember(vm, id) {
            vm.observeDownload(id).map<ImageModelDownloadStatus, Result<ImageModelDownloadStatus>> { Result.success(it) }
                .catch { emit(Result.failure(it)) }
        }.collectAsStateWithLifecycle(null)
    }
    val status = transfer?.getOrNull()
    val needed = status?.takeIf { it.totalBytes > 0 }?.requiredFreeBytes ?: manifest.requiredFreeBytes()
    val reserve = if (needsSafetyWeights == false) 0L else ImageSafetyWeights.BYTES
    val snapshot = device?.let { it.copy(freeStorageBytes = (it.freeStorageBytes - reserve).coerceAtLeast(0)) }
    // What the phone can run (shown as a warning) and what it can download are separate:
    // a file too big for this phone's RAM can still be downloaded; Studio refuses to load it.
    val fit = snapshot?.let { ImageModelFitPolicy.evaluate(manifest, it, installed, needed) }
    val downloadFit = snapshot?.let { ImageModelFitPolicy.downloadFit(manifest, it, installed, needed) }
    val row = studioModelFileState(status, installed, file.sizeBytes, 0L)
    val resources = LocalResources.current
    val start = { confirm = true }
    if (fit != null && fit != ImageModelFit.READY && !installed) {
        Text(stringResource(studioFitText(fit)), style = MaterialTheme.typography.bodySmall,
            color = if (fit.allowsTransfer) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
    }
    if (transfer?.isFailure == true) ImageBrowseLoadFailure { retry++ }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    ModelDownloadFileCard(
        fileName = file.name, hasVisionSupport = false, state = row.row, fileSize = file.sizeBytes,
        sizeStatus = FileSizeStatus.KNOWN, isLoadable = fit?.allowsTransfer == true,
        fitLevel = studioFileFit(fit), isRecommended = recommended, contextLength = null,
        error = if (failed || status?.phase == ImageModelDownloadPhase.FAILED) stringResource(R.string.image_downloads_failed) else null,
        onDownload = start, onResume = start, onPause = { operate { vm.pause(id) } },
        onDiscard = { discard = true }, onDownloadedClick = { if (installed) onUse(id) },
        showTextModelMetadata = false, transferActionsEnabled = !busy,
        canStartDownload = !busy && transfer?.isFailure != true && status != null && downloadFit?.allowsTransfer == true &&
            (choice != null || hubFile != null),
        verificationLabel = if (row.verifying) stringResource(R.string.image_downloads_verifying) else null,
    )
    if (confirm) {
        val size = Formatters.formatBytes(file.sizeBytes, resources)
        when {
            choice != null -> ImageDownloadConsentSheet(choice, size,
                onDismiss = { confirm = false }, accept = { confirm = false; operate { vm.schedule(choice) } })
            hubFile != null -> ImageDownloadConsentSheet(
                title = manifest.displayName ?: file.name,
                size = size,
                documents = listOf(ImageConsentDocument(imageLicenseLabel(hubFile.licenseTag), hubFile.manifest.id) {
                    vm.license(hubFile).text
                }),
                sourcePageUrl = "https://huggingface.co/${hubFile.repoId}/tree/${hubFile.revision}",
                onDismiss = { confirm = false },
                accept = {
                    confirm = false
                    operate { vm.schedule(hubFile, vm.license(hubFile)) }
                },
            )
            else -> LaunchedEffect(Unit) { confirm = false }
        }
    }
    if (discard) AlertDialog(
        onDismissRequest = { discard = false }, title = { Text(stringResource(R.string.downloads_cancel_title)) },
        text = { Text(stringResource(R.string.downloads_cancel_body)) },
        confirmButton = {
            TextButton(onClick = { discard = false; operate { vm.discard(id) } }) {
                Text(stringResource(R.string.downloads_cancel_confirm))
            }
        },
        dismissButton = { TextButton(onClick = { discard = false }) { Text(stringResource(R.string.downloads_cancel_keep)) } },
    )
}
