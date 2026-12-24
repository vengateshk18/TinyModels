package com.ai.tinymodels.feature.chat.components

import com.ai.tinymodels.core.ui.rememberHaptics
import com.ai.tinymodels.feature.documents.ComposerDocuments
import com.ai.tinymodels.data.documents.LibraryDocument
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Description
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.MutableState
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.TinyConstants
import com.ai.tinymodels.core.ui.components.bottomSheetTopSafePadding
import com.ai.tinymodels.feature.chat.model.ComposerAction
import com.ai.tinymodels.feature.chat.model.ComposerPolicy
import com.ai.tinymodels.feature.chat.model.ModelChipState
import com.ai.tinymodels.feature.chat.model.GenerationState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.ai.tinymodels.feature.chat.model.PlusMenuItem
import com.ai.tinymodels.feature.chat.model.buildPlusMenuItems

/** Owns the chat draft, local attachments and tools sheet. The room handles IME insets. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatInputBar(
    generation: GenerationState,
    canSend: Boolean,
    onSend: (String, android.net.Uri?) -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    isCompacting: Boolean = false,
    /** True when a model is loaded (field stays editable while streaming). */
    isModelReady: Boolean = true,
    /** Global availability gate for the web_search tool (Settings switch). */
    webSearchAvailable: Boolean = true,
    /** Per-chat opt-in state for the web_search tool. */
    webSearchEnabled: Boolean = false,
    /** Toggle the per-chat web_search tool. */
    onToggleWebSearch: (Boolean) -> Unit = {},
    /** How many tools and skills this chat sends (web search is counted by its own switch). */
    activeTools: Int = 0,
    /** Opens the Tools & skills screen. */
    onOpenTools: () -> Unit = {},
    /** Whether the loaded model has a vision encoder (hides photo entry when false). */
    supportsVision: Boolean = false,
    /** Whether the microphone is currently listening for voice input. */
    isListening: Boolean = false,
    /** Voice input released and waiting for speech-to-text processing. */
    isVoiceProcessing: Boolean = false,
    /** Current microphone RMS level in dB (approx -2..10) for listening animation. */
    voiceRmsDb: Float = Float.NaN,
    /** Normalized low-to-high frequency bands while the recognizer supplies PCM. */
    voiceSpectrum: List<Float> = emptyList(),
    model: ModelChipState = ModelChipState.NotSelected,
    onChooseModel: (() -> Unit)? = null,
    modelPickerLocked: Boolean = false,
    onOpenVoiceMode: (() -> Unit)? = null,
    /** Starts dictation into the draft. */
    onStartDictation: (() -> Unit)? = null,
    /** Stops the mic so the user can review the transcript. */
    onFinishDictation: () -> Unit = {},
    generatedAttachment: String? = null,
    onGeneratedAttachmentConsumed: () -> Unit = {},
    onOpenImageStudio: (() -> Unit)? = null,
    onUseAppBackground: (() -> Unit)? = null,
    /** What this chat answers from; shown above the draft. */
    documents: List<LibraryDocument> = emptyList(),
    readingDocument: Boolean = false,
    onOpenDocuments: (() -> Unit)? = null,
    replyLanguage: String = "",
    onOpenReplyLanguage: (() -> Unit)? = null,
    validateContext: (String, Boolean) -> Boolean = { _, _ -> true },
    onSubmit: ((String, android.net.Uri?, () -> Unit) -> Unit)? = null,
    draft: MutableState<TextFieldValue> = rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }
) {
    // Saved across configuration changes (rotation, dark-mode switch, resize)
    // so an in-progress message and its attached photo are never dropped.
    val haptics = rememberHaptics()
    val text = draft.value.text
    var menuExpanded by remember { mutableStateOf(false) }
    var pickedImageUri by rememberSaveable { mutableStateOf<android.net.Uri?>(null) }
    var pendingCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(generatedAttachment) {
        val result = generatedAttachment ?: return@LaunchedEffect
        pickedImageUri = android.net.Uri.parse(result)
        onGeneratedAttachmentConsumed()
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    val isGenerating = generation == GenerationState.GENERATING
    val keyboard = LocalSoftwareKeyboardController.current
    val action = ComposerPolicy.action(
        text, pickedImageUri != null, onOpenVoiceMode != null,
        isListening, isVoiceProcessing, isGenerating, isCompacting
    )
    val sendEnabled = ComposerPolicy.canSubmit(
        text, pickedImageUri != null, supportsVision,
        ready = canSend && isModelReady && action == ComposerAction.SEND
    )
    val pickPhoto = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> pickedImageUri = uri }
    val takePhoto = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            pendingCameraUriString?.let { pickedImageUri = android.net.Uri.parse(it) }
        }
        pendingCameraUriString = null
    }

    fun doSend() {
        val submittedText = draft.value.text
        val submittedPhoto = pickedImageUri
        val trimmed = submittedText.trim()
        if (!sendEnabled || !validateContext(trimmed, submittedPhoto != null)) return
        haptics.tick()
        val clearAcceptedDraft: () -> Unit = {
            // Search/compaction can take time. Never clear a different draft
            // or a replacement attachment that the user added while waiting.
            if (draft.value.text == submittedText && pickedImageUri == submittedPhoto) {
                draft.value = TextFieldValue()
                pickedImageUri = null
                keyboard?.hide()
            }
        }
        if (onSubmit == null) {
            onSend(trimmed, submittedPhoto)
            clearAcceptedDraft()
        } else {
            onSubmit(trimmed, submittedPhoto, clearAcceptedDraft)
        }
    }

    ChatComposerSurface(
        draft = draft,
        model = model,
        isModelReady = isModelReady,
        webSearch = webSearchAvailable && webSearchEnabled,
        action = action,
        sendEnabled = sendEnabled,
        onOptions = { menuExpanded = true },
        onChooseModel = onChooseModel,
        modelPickerLocked = modelPickerLocked,
        onStartDictation = onStartDictation,
        onPrimary = {
            when (action) {
                ComposerAction.SEND -> doSend()
                ComposerAction.STOP -> onStop()
                ComposerAction.FINISH_DICTATION -> onFinishDictation()
                ComposerAction.VOICE -> {
                    keyboard?.hide()
                    onOpenVoiceMode?.invoke()
                }
                ComposerAction.PROCESSING, ComposerAction.COMPACTING -> Unit
            }
        },
        voiceRmsDb = voiceRmsDb,
        voiceSpectrum = voiceSpectrum,
        modifier = modifier,
        attachment = if (pickedImageUri == null && documents.isEmpty() && !readingDocument) null else {
            {
                ComposerDocuments(documents, readingDocument) { onOpenDocuments?.invoke() }
                pickedImageUri?.let { uri -> PhotoPreviewRow(uri, supportsVision, onRemove = { pickedImageUri = null }) }
            }
        }
    )

    if (menuExpanded) {
        val menuItems = buildPlusMenuItems(
            webSearchAvailable = webSearchAvailable,
            webSearchEnabled = webSearchEnabled,
            canAttachPhoto = isModelReady && !isGenerating && !isCompacting,
            supportsVision = supportsVision,
            activeTools = activeTools
        )
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { menuExpanded = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentWindowInsets = { WindowInsets(0) },
            modifier = Modifier.bottomSheetTopSafePadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.systemBars.union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 16.dp)
            ) {
                Text(
                    text = stringResource(R.string.chat_options_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.chat_options_sheet_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(20.dp))

                onOpenImageStudio?.let { open ->
                    ChatOptionActionRow(
                        icon = Icons.Filled.AutoAwesome,
                        title = stringResource(R.string.image_entry_studio),
                        subtitle = stringResource(R.string.image_entry_subtitle),
                        enabled = !isGenerating && !isCompacting,
                        onClick = {
                            menuExpanded = false
                            keyboard?.hide()
                            open()
                        }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
                onOpenDocuments?.let { open ->
                    ChatOptionActionRow(
                        icon = Icons.Filled.Description,
                        title = stringResource(R.string.documents_title),
                        subtitle = if (documents.isEmpty()) stringResource(R.string.documents_menu_subtitle)
                            else pluralStringResource(R.plurals.documents_count, documents.size, documents.size),
                        enabled = !isGenerating && !isCompacting,
                        onClick = {
                            menuExpanded = false
                            keyboard?.hide()
                            open()
                        }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
                onOpenReplyLanguage?.let { open ->
                    ChatOptionActionRow(
                        icon = Icons.Filled.Translate,
                        title = stringResource(R.string.reply_language_title),
                        subtitle = replyLanguageName(replyLanguage),
                        enabled = !isGenerating && !isCompacting,
                        onClick = {
                            menuExpanded = false
                            keyboard?.hide()
                            open()
                        }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
                onUseAppBackground?.let { reset ->
                    ChatOptionActionRow(
                        icon = Icons.Filled.Image,
                        title = stringResource(R.string.image_entry_clear_wallpaper),
                        subtitle = null,
                        enabled = !isGenerating,
                        onClick = {
                            menuExpanded = false
                            reset()
                        }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
                menuItems.forEachIndexed { index, item ->
                    when (item) {
                        is PlusMenuItem.TakePhoto -> {
                            ChatOptionActionRow(
                                icon = Icons.Filled.CameraAlt,
                                title = stringResource(R.string.chat_options_take_photo),
                                subtitle = item.disabledReasonRes?.let { stringResource(it) }
                                    ?: stringResource(R.string.chat_options_take_photo_subtitle),
                                enabled = item.enabled,
                                onClick = {
                                    val uri = createCameraCaptureUri(context)
                                    pendingCameraUriString = uri.toString()
                                    takePhoto.launch(uri)
                                    menuExpanded = false
                                }
                            )
                        }
                        is PlusMenuItem.AttachPhoto -> {
                            ChatOptionActionRow(
                                icon = Icons.Filled.Image,
                                title = stringResource(R.string.chat_options_attach_photo),
                                subtitle = item.disabledReasonRes?.let { stringResource(it) }
                                    ?: stringResource(R.string.chat_options_attach_photo_subtitle),
                                enabled = item.enabled,
                                onClick = {
                                    pickPhoto.launch(TinyConstants.MIME_TYPE_IMAGE_ANY)
                                    menuExpanded = false
                                }
                            )
                        }
                        is PlusMenuItem.WebSearch -> {
                            ChatOptionToggleRow(
                                icon = Icons.Filled.Search,
                                title = stringResource(R.string.chat_options_web_search),
                                subtitle = if (item.enabled) stringResource(R.string.chat_options_web_search_subtitle)
                                    else stringResource(R.string.chat_options_web_search_unavailable),
                                checked = item.checked,
                                enabled = item.enabled,
                                onCheckedChange = { onToggleWebSearch(it) }
                            )
                        }
                        is PlusMenuItem.Tools -> {
                            ChatOptionActionRow(
                                icon = Icons.Filled.Build,
                                title = stringResource(R.string.chat_options_tools),
                                subtitle = if (item.activeCount > 0) {
                                    stringResource(R.string.chat_options_tools_active, item.activeCount)
                                } else {
                                    stringResource(R.string.chat_options_tools_subtitle)
                                },
                                enabled = true,
                                onClick = {
                                    menuExpanded = false
                                    onOpenTools()
                                }
                            )
                        }
                    }
                    if (index < menuItems.lastIndex) Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

/**
 * Thumbnail of the picked photo above the input row, with a remove button.
 * Decoded downsampled from the content URI so the preview stays light.
 */
@Composable
private fun PhotoPreviewRow(
    uri: android.net.Uri,
    supportsVision: Boolean,
    onRemove: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val bitmap = remember(uri) {
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val bytes = input.readBytes()
                val bounds = android.graphics.BitmapFactory.Options()
                    .apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 256) sample *= 2
                android.graphics.BitmapFactory.decodeByteArray(
                    bytes, 0, bytes.size,
                    android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                )
            }
        } catch (_: Throwable) {
            null
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.chat_photo_to_send_content_description),
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp)),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            stringResource(if (supportsVision) R.string.chat_photo_attached else R.string.chat_attach_photo_unavailable),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onRemove, modifier = Modifier.size(48.dp)) {
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(R.string.chat_remove_photo_content_description),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}


@Composable
private fun ChatOptionActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String?,
    enabled: Boolean,
    onClick: () -> Unit
) {
    androidx.compose.material3.Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        color = if (enabled) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(12.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (enabled) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                            alpha = if (enabled) 1f else 0.6f
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatOptionToggleRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    androidx.compose.material3.Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        color = if (enabled && checked) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(12.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (enabled && checked) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.5f)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                        alpha = if (enabled) 1f else 0.6f
                    )
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
        }
    }
}

private fun createCameraCaptureUri(context: android.content.Context): android.net.Uri {
    val dir = java.io.File(context.cacheDir, "camera_images").apply { mkdirs() }
    val file = java.io.File(dir, "camera_${java.util.UUID.randomUUID()}.jpg")
    return androidx.core.content.FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file
    )
}

/**
 * A proper blinking caret shown while the assistant streams a reply.
 * A slim rounded bar that fades in/out — replaces the old block character.
 */
@Composable
fun StreamingCursor(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary
) {
    val transition = rememberInfiniteTransition(label = "cursorBlink")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cursorAlpha"
    )
    Box(
        modifier = modifier
            .size(width = 3.dp, height = 16.dp)
            .alpha(alpha)
            .background(color = color, shape = RoundedCornerShape(2.dp))
    )
}
