package com.ai.tinymodels.feature.storage

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.feature.storage.StorageRemoval.All
import java.text.NumberFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StorageDetailsSheet(
    area: StorageArea,
    breakdown: StorageBreakdown,
    dismiss: () -> Unit,
    request: (StorageRemoval) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        StorageDetailList(area, breakdown, dismiss, request)
    }
}

@Composable
private fun StorageDetailList(
    area: StorageArea,
    breakdown: StorageBreakdown,
    dismiss: () -> Unit,
    request: (StorageRemoval) -> Unit
) {
    // Include the header in scrolling content so even a short landscape window can reach every action.
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(area.title()), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        measuredSize(breakdown.bytesFor(area)),
                        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = dismiss) { Icon(Icons.Filled.Close, stringResource(R.string.common_close)) }
            }
        }
        with(breakdown) {
            when (area) {
                StorageArea.MODELS -> {
                    if (downloadedModelItems.isEmpty()) item { StorageCaption(stringResource(R.string.storage_no_downloaded_models)) }
                    items(downloadedModelItems, key = { it.path }) { file ->
                        StorageFileRow(file.displayName, file.modelId, measuredSize(file.sizeBytes)) {
                            request(StorageRemoval.Model(file))
                        }
                    }
                }
                StorageArea.PARTIAL -> {
                    item {
                        StorageCaption(
                            if (partialDownloadItems.isEmpty()) stringResource(R.string.storage_no_partial_downloads)
                            else stringResource(R.string.storage_partial_downloads_subtitle, pausedDownloadCount)
                        )
                    }
                    items(partialDownloadItems, key = { it.path }) { file ->
                        val subtitle = if (file.active) stringResource(R.string.notification_downloading_title) else file.detail
                        StorageFileRow(file.displayName, subtitle, measuredSize(file.sizeBytes), enabled = !file.active) {
                            request(StorageRemoval.Partial(file))
                        }
                    }
                }
                StorageArea.ORPHAN -> {
                    item {
                        StorageCaption(stringResource(
                            if (orphanFileItems.isEmpty()) R.string.storage_no_orphan_files
                            else R.string.storage_orphan_files_subtitle
                        ))
                    }
                    items(orphanFileItems, key = { it.path }) { file ->
                        StorageFileRow(file.displayName, file.detail, measuredSize(file.sizeBytes)) {
                            request(StorageRemoval.Orphan(file))
                        }
                    }
                }
                StorageArea.CHATS -> chatDetails(breakdown, request)
                StorageArea.DISCOVER -> discoverItems(breakdown, request)
                StorageArea.GENERATED -> item {
                    CleanupCard(
                        title = stringResource(R.string.storage_images_count, generatedImageCount),
                        detail = stringResource(R.string.storage_generated_note),
                        target = All.GENERATED, enabled = hasData(All.GENERATED), request = request
                    )
                }
                StorageArea.IMAGE_MODELS -> item {
                    CleanupCard(
                        title = stringResource(R.string.storage_image_models),
                        detail = stringResource(R.string.storage_image_models_note),
                        target = All.IMAGE_MODELS, enabled = hasData(All.IMAGE_MODELS), request = request
                    )
                }
                StorageArea.GAMES -> item {
                    CleanupCard(
                        title = stringResource(R.string.storage_games_count, gameCount),
                        detail = stringResource(R.string.storage_game_note),
                        target = All.GAMES, enabled = hasData(All.GAMES), request = request
                    )
                }
                StorageArea.DOCUMENTS -> item {
                    CleanupCard(
                        title = pluralStringResource(R.plurals.storage_documents_count, documentCount, documentCount),
                        detail = stringResource(R.string.storage_documents_note),
                        target = All.DOCUMENTS, enabled = hasData(All.DOCUMENTS), request = request
                    )
                }
                StorageArea.ADD_ONS -> item {
                    CleanupCard(
                        title = stringResource(R.string.storage_addons),
                        detail = stringResource(R.string.storage_addons_note),
                        target = All.ADD_ONS, enabled = hasData(All.ADD_ONS), request = request
                    )
                }
                StorageArea.MEDIA -> item {
                    CleanupCard(
                        title = stringResource(R.string.storage_app_cache),
                        detail = stringResource(R.string.storage_media_note),
                        target = All.MEDIA, enabled = hasData(All.MEDIA), request = request
                    )
                }
            }
        }
    }
}

private fun LazyListScope.chatDetails(data: StorageBreakdown, request: (StorageRemoval) -> Unit) {
    item {
        CleanupCard(
            title = stringResource(R.string.storage_shared_database),
            detail = measuredSize(data.databaseBytes + data.databaseWalBytes) + "\n" +
                stringResource(R.string.storage_database_note)
        )
    }
    item {
        CleanupCard(
            title = stringResource(R.string.storage_chat_images),
            detail = measuredSize(data.chatImageBytes) + " · " + stringResource(R.string.storage_images_count, data.chatImageCount),
            target = All.IMAGES, enabled = data.hasData(All.IMAGES), request = request
        )
    }
    if (data.wallpaperBytes > 0L) item {
        CleanupCard(
            title = stringResource(R.string.storage_wallpapers),
            detail = measuredSize(data.wallpaperBytes),
            target = All.WALLPAPERS, enabled = data.hasData(All.WALLPAPERS), request = request
        )
    }
    item {
        val tokens = NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(data.totalTokensGenerated)
        CleanupCard(
            title = stringResource(R.string.storage_chats_summary, data.chatCount, data.messageCount),
            detail = stringResource(R.string.storage_total_tokens) + ": " + tokens,
            target = All.CHATS, enabled = data.hasData(All.CHATS), request = request
        )
    }
    items(data.chatItems, key = { it.chatId }) { chat ->
        StorageFileRow(
            title = chat.title.ifBlank { stringResource(R.string.storage_untitled_chat) },
            detail = stringResource(R.string.storage_chat_messages_count, chat.messageCount)
        ) { request(StorageRemoval.Chat(chat)) }
    }
}

private fun LazyListScope.discoverItems(data: StorageBreakdown, request: (StorageRemoval) -> Unit) {
    item {
        CleanupCard(
            title = stringResource(R.string.storage_discover_cache),
            detail = measuredSize(data.discoverCacheBytes),
            target = All.DISCOVER, enabled = data.hasData(All.DISCOVER), request = request
        )
    }
    item {
        CleanupCard(
            title = stringResource(R.string.storage_paper_pdfs),
            detail = measuredSize(data.paperPdfBytes) + " · " + stringResource(R.string.storage_files_count, data.paperPdfCount),
            target = All.PDFS, enabled = data.hasData(All.PDFS), request = request
        )
    }
    item {
        CleanupCard(
            title = stringResource(R.string.storage_reading_positions),
            detail = stringResource(R.string.storage_reading_positions_count, data.readingPositionCount),
            target = All.READING, enabled = data.hasData(All.READING), request = request
        )
    }
    item {
        CleanupCard(
            title = stringResource(R.string.storage_follows_count, data.discoverFollowCount),
            detail = stringResource(if (data.discoverDigestEnabled) R.string.storage_digest_on else R.string.storage_digest_off),
            target = All.FOLLOWS, enabled = data.hasData(All.FOLLOWS), request = request
        )
    }
}

@Composable
private fun CleanupCard(
    title: String,
    detail: String,
    target: All? = null,
    enabled: Boolean = false,
    request: (StorageRemoval) -> Unit = {}
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shape = RoundedCornerShape(18.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (target != null) {
                if (enabled) {
                    TextButton(
                        onClick = { request(target) },
                        modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.DeleteOutline, null)
                        Text(stringResource(target.actionLabel()), Modifier.padding(start = 8.dp))
                    }
                } else {
                    Text(
                        stringResource(R.string.storage_empty),
                        Modifier.padding(bottom = 6.dp),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageFileRow(
    title: String,
    detail: String,
    size: String? = null,
    enabled: Boolean = true,
    onDelete: () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shape = RoundedCornerShape(18.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (detail.isNotBlank() && detail != title) StorageCaption(detail)
                size?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
            }
            IconButton(enabled = enabled, onClick = onDelete) {
                Icon(Icons.Filled.DeleteOutline, stringResource(R.string.storage_clear_item, title))
            }
        }
    }
}

@Composable
internal fun RemovalConfirmation(target: StorageRemoval, dismiss: () -> Unit, confirm: () -> Unit) {
    val title = when (target) {
        is StorageRemoval.Chat -> R.string.storage_delete_chat_title
        All.RESET -> R.string.storage_reset_confirm_title
        is All -> target.actionLabel()
        else -> R.string.storage_delete_confirm_title
    }
    val body = when (target) {
        is StorageRemoval.Model -> stringResource(R.string.storage_delete_model_file_body, target.file.fileName)
        is StorageRemoval.Partial -> stringResource(R.string.storage_delete_partial_body, target.file.displayName)
        is StorageRemoval.Orphan -> stringResource(R.string.storage_delete_orphan_body, target.file.displayName)
        is StorageRemoval.Chat -> stringResource(
            R.string.storage_delete_chat_body, target.chat.title.ifBlank { stringResource(R.string.storage_untitled_chat) }
        )
        is All -> stringResource(target.warning())
    }
    // The same filename can occur under different model repositories.
    val scope = when (target) {
        is StorageRemoval.Model -> target.file.modelId
        is StorageRemoval.Partial -> target.file.detail
        is StorageRemoval.Orphan -> target.file.detail
        else -> null
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(body)
                if (!scope.isNullOrBlank()) StorageCaption(scope)
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) { Text(stringResource(R.string.common_cancel)) }
        },
        confirmButton = {
            TextButton(
                onClick = confirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text(stringResource(if (target == All.RESET) R.string.storage_reset_confirm_action else R.string.storage_delete))
            }
        }
    )
}

private fun All.actionLabel(): Int = when (this) {
    All.CHATS -> R.string.settings_clear_chat_history
    All.IMAGES -> R.string.storage_clear_chat_images
    All.GENERATED -> R.string.storage_clear_generated
    All.IMAGE_MODELS -> R.string.storage_clear_image_models
    All.WALLPAPERS -> R.string.storage_clear_wallpapers
    All.GAMES -> R.string.storage_clear_games
    All.DOCUMENTS -> R.string.storage_clear_documents
    All.ADD_ONS -> R.string.storage_clear_addons
    All.DISCOVER -> R.string.storage_clear_discover_cache
    All.PDFS -> R.string.storage_clear_paper_pdfs
    All.READING -> R.string.storage_clear_reading_positions
    All.FOLLOWS -> R.string.storage_clear_follows
    All.MEDIA -> R.string.storage_clear_cache
    All.RESET -> R.string.storage_reset_app
}

private fun All.warning(): Int = when (this) {
    All.CHATS -> R.string.storage_chats_clear_body
    All.IMAGES -> R.string.storage_clear_chat_images_body
    All.GENERATED -> R.string.storage_clear_generated_body
    All.IMAGE_MODELS -> R.string.storage_clear_image_models_body
    All.WALLPAPERS -> R.string.storage_clear_wallpapers_body
    All.GAMES -> R.string.storage_clear_games_body
    All.DOCUMENTS -> R.string.storage_clear_documents_body
    All.ADD_ONS -> R.string.storage_clear_addons_body
    All.DISCOVER -> R.string.storage_clear_discover_cache_body
    All.PDFS -> R.string.storage_clear_paper_pdfs_body
    All.READING -> R.string.storage_clear_reading_positions_body
    All.FOLLOWS -> R.string.storage_clear_follows_body
    All.MEDIA -> R.string.storage_clear_cache_body
    All.RESET -> R.string.storage_reset_confirm_body
}

@Preview(widthDp = 390, heightDp = 760)
@Composable
private fun StorageDiscoverPreview() {
    TinyModelsTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            StorageDetailList(
                StorageArea.DISCOVER,
                StorageBreakdown(
                    discoverCacheBytes = 24_000_000, discoverFollowCount = 3, discoverDigestEnabled = true,
                    readingPositionCount = 7, paperPdfBytes = 14_586_245, paperPdfCount = 2
                ),
                {}, {}
            )
        }
    }
}
