package com.ai.tinymodels.feature.imagegen

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.ai.tinymodels.data.imagegen.GeneratedImage
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ui.components.safeDrawingInsets
import com.ai.tinymodels.data.imagegen.GeneratedImageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class ImageGalleryViewModel @Inject constructor(
    private val repository: GeneratedImageRepository,
    private val imageModels: com.ai.tinymodels.data.imagegen.ImageModelRepository? = null,
) : ViewModel() {
    suspend fun model(id: String) = imageModels?.resolveManifest(id)

    var snapshot by mutableStateOf<ImageGallerySnapshot?>(null)
        private set
    var loadFailed by mutableStateOf(false)
        private set
    var deleting by mutableStateOf(false)
        private set
    var deleteFailed by mutableStateOf(false)
        private set

    // A navigation-scoped ViewModel survives rotation. Do not put potentially large
    // delete-all ID lists (or private gallery contents) in Android's saved-state Bundle.
    var confirmationIds by mutableStateOf<List<String>?>(null)
        private set

    fun requestDeletion(ids: List<String>) {
        if (!deleting && ids.isNotEmpty()) confirmationIds = ids.toList()
    }

    fun dismissConfirmation() { confirmationIds = null }

    fun confirmDeletion() {
        val confirmed = confirmationIds ?: return
        dismissConfirmation()
        delete(confirmed)
    }
    var saving by mutableStateOf(false)
        private set
    var saveResult by mutableStateOf<Boolean?>(null)
        private set

    fun saveToPhone(id: String) {
        if (saving || deleting || snapshot?.find(id) == null) return
        saving = true
        viewModelScope.launch {
            try {
                repository.saveToPhone(id)
                saveResult = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                saveResult = false
            } finally {
                saving = false
            }
        }
    }

    fun consumeSaveResult() { saveResult = null }

    private var observer: Job? = null

    init { observe() }

    fun observe() {
        observer?.cancel()
        loadFailed = false
        observer = viewModelScope.launch {
            try {
                repository.observeAll()
                    .map(::ImageGallerySnapshot)
                    .flowOn(Dispatchers.Default)
                    .collect { snapshot = it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                loadFailed = true
            }
        }
    }

    fun delete(confirmed: List<String>) {
        if (deleting) return
        val ids = snapshot?.stillPresent(confirmed) ?: return
        deleting = true
        viewModelScope.launch {
            try {
                // Never clear a new render that arrived while the dialog was open.
                for (id in ids) repository.delete(id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                deleteFailed = true
            } finally {
                deleting = false
            }
        }
    }

    fun dismissError() { deleteFailed = false }
    suspend fun shareUri(id: String): Uri = repository.shareUri(id)
}

/** Only accepts the metadata-free content URI produced by GeneratedImageRepository. */
internal fun shareGeneratedImage(context: Context, uri: Uri) {
    require(uri.scheme == "content")
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, null))
}

@Composable
internal fun ImageGalleryScreen(
    onBack: () -> Unit,
    onRegenerate: (String) -> Unit,
    onUseInChat: (String) -> Unit,
    onSetAsBackground: ((String) -> Unit)? = null,
    viewModel: ImageGalleryViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val deleteError = stringResource(R.string.image_gallery_delete_failed)
    val shareError = stringResource(R.string.image_gallery_share_failed)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val grid = rememberLazyGridState()
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    var sharing by remember { mutableStateOf(false) }
    // Tiles animate in once; scrolling back to them should not replay the entrance.
    val revealed = remember { mutableSetOf<String>() }
    val snapshot = viewModel.snapshot
    val image = snapshot?.find(selection)
    // The detail view keeps its image while it animates away.
    val lastImage = remember { mutableStateOf<GeneratedImage?>(null) }
    if (image != null) lastImage.value = image
    val busy = sharing || viewModel.deleting || viewModel.saving
    val back: () -> Unit = { if (selection == null) onBack() else selection = null }
    BackHandler(enabled = selection != null, onBack = back)
    LaunchedEffect(snapshot, selection) {
        if (snapshot != null && image == null) selection = null
    }
    val savedMessage = stringResource(R.string.image_result_saved, stringResource(R.string.image_saved_album))
    val saveFailure = stringResource(R.string.image_result_save_failed)
    LaunchedEffect(viewModel.saveResult) {
        viewModel.saveResult?.let { success ->
            snackbar.showSnackbar(if (success) savedMessage else saveFailure)
            viewModel.consumeSaveResult()
        }
    }
    LaunchedEffect(viewModel.deleteFailed) {
        if (viewModel.deleteFailed) {
            snackbar.showSnackbar(deleteError)
            viewModel.dismissError()
        }
    }
    val colors = MaterialTheme.colorScheme
    Scaffold(
        topBar = {
            StudioTopBar(
                title = stringResource(if (image == null) R.string.image_gallery_title else R.string.image_gallery_detail),
                onBack = back,
            )
        },
        contentWindowInsets = safeDrawingInsets,
        containerColor = colors.surfaceContainerLow,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val screen = when {
            viewModel.loadFailed -> GalleryScreen.Failed
            snapshot == null -> GalleryScreen.Loading
            image != null -> GalleryScreen.Detail
            snapshot.entries.isEmpty() -> GalleryScreen.Empty
            else -> GalleryScreen.Grid
        }
        AnimatedContent(
            targetState = screen,
            modifier = Modifier.fillMaxSize().padding(padding),
            transitionSpec = {
                if (targetState == GalleryScreen.Detail) {
                    (fadeIn(tween(280)) + scaleIn(tween(320), initialScale = .92f))
                        .togetherWith(fadeOut(tween(180)))
                } else {
                    fadeIn(tween(260)).togetherWith(fadeOut(tween(160)) + scaleOut(tween(220), targetScale = .94f))
                }
            },
            label = "Gallery screen",
        ) { shown ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when (shown) {
                    GalleryScreen.Failed -> GalleryMessage(
                        R.string.image_gallery_load_failed, R.string.common_retry, viewModel::observe,
                    )
                    GalleryScreen.Loading -> CircularProgressIndicator()
                    GalleryScreen.Empty -> GalleryMessage(R.string.image_gallery_empty, R.string.common_back, onBack)
                    GalleryScreen.Detail -> (image ?: lastImage.value)?.let { detail ->
                        val manifest by androidx.compose.runtime.produceState<com.ai.tinymodels.core.imagegen.ImageModelManifest?>(
                            null, detail.modelId,
                        ) { value = runCatching { viewModel.model(detail.modelId) }.getOrNull() }
                        ImageDetailScreen(
                            image = detail,
                            resolvedModel = manifest,
                            previewAdActive = screen == GalleryScreen.Detail &&
                                image?.id == detail.id && viewModel.confirmationIds == null,
                            busy = busy,
                            onRegenerate = { onRegenerate(detail.id) },
                            onUseInChat = { onUseInChat(detail.id) },
                            onSetAsBackground = onSetAsBackground?.let { apply -> { apply(detail.id) } },
                            onDelete = { viewModel.requestDeletion(listOf(detail.id)) },
                            onSave = { viewModel.saveToPhone(detail.id) },
                            onShare = {
                                if (!busy) {
                                    sharing = true
                                    scope.launch {
                                        try {
                                            val uri = viewModel.shareUri(detail.id)
                                            if (selection == detail.id && lifecycle.currentState == Lifecycle.State.RESUMED) {
                                                shareGeneratedImage(context, uri)
                                            }
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            snackbar.showSnackbar(shareError)
                                        } finally {
                                            sharing = false
                                        }
                                    }
                                }
                            },
                        )
                    }
                    GalleryScreen.Grid -> if (snapshot != null) LazyVerticalGrid(
                        columns = GridCells.Adaptive(150.dp),
                        state = grid,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "summary") {
                            GallerySummary(snapshot, busy) { viewModel.requestDeletion(snapshot.deletionIds()) }
                        }
                        itemsIndexed(snapshot.entries, key = { _, record -> record.id }) { index, record ->
                            val first = remember(record.id) { revealed.add(record.id) }
                            GalleryTile(
                                record = record,
                                enabled = !busy,
                                onClick = { selection = record.id },
                                modifier = Modifier.animateItem().studioEntrance(index % 6, enabled = first),
                            )
                        }
                        if (screen == GalleryScreen.Grid && snapshot.entries.size >= 4 &&
                            !busy && viewModel.confirmationIds == null
                        ) {
                            item(key = "gallery-ad", span = { GridItemSpan(maxLineSpan) }, contentType = "native-ad") {
                                NativeAdSlot(AdPlacement.ImageGallery, verticalSpacing = 32.dp)
                            }
                        }
                    }
                }
            }
        }
    }

    viewModel.confirmationIds?.let { ids ->
        AlertDialog(
            onDismissRequest = viewModel::dismissConfirmation,
            title = { Text(stringResource(R.string.image_gallery_delete_title)) },
            text = { Text(stringResource(R.string.image_gallery_delete_body, ids.size)) },
            confirmButton = {
                TextButton(onClick = viewModel::confirmDeletion) {
                    Text(stringResource(R.string.common_delete), color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissConfirmation) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }
}

private enum class GalleryScreen { Failed, Loading, Empty, Detail, Grid }

@Composable
private fun GallerySummary(snapshot: ImageGallerySnapshot, busy: Boolean, onDeleteAll: () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(24.dp), color = colors.surface, modifier = Modifier.studioEntrance()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(colors.primaryContainer, colors.tertiaryContainer))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Collections, null, tint = colors.onPrimaryContainer)
            }
            Text(
                stringResource(
                    R.string.image_gallery_usage, snapshot.entries.size,
                    Formatter.formatShortFileSize(context, snapshot.bytes),
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Crossfade(busy, label = "Gallery busy") { working ->
                if (working) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                } else {
                    IconButton(onClick = onDeleteAll) {
                        Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.image_gallery_all))
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryTile(record: GeneratedImage, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    var isPreviewDecoded by remember(record.file) { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        // Child roles are not merged into the clickable tile; expose the
        // image role on that single accessible target once the preview decodes.
        modifier = modifier.studioPressScale(interaction, .95f).semantics {
            if (isPreviewDecoded) role = Role.Image
        },
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            GalleryArtwork(
                record, Modifier.fillMaxSize(), thumbnail = true,
                onDecoded = { isPreviewDecoded = it },
            )
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .72f))))
                    .padding(start = 12.dp, end = 12.dp, top = 28.dp, bottom = 10.dp),
            ) {
                Text(
                    text = record.request.prompt,
                    // The preview already announces the prompt. Keep this visual
                    // caption out of the accessibility tree to avoid repetition.
                    modifier = Modifier.clearAndSetSemantics { },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@Composable
private fun GalleryMessage(message: Int, action: Int, onClick: () -> Unit) {
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp).studioEntrance(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface) {
            StudioMotionHero(StudioMotionStage.Editing, Modifier.widthIn(max = 360.dp).fillMaxWidth().height(170.dp))
        }
        Text(stringResource(message), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        Button(onClick = onClick) { Text(stringResource(action)) }
    }
}
