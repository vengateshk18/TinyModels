package com.ai.tinymodels.feature.imagegen

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import com.ai.tinymodels.data.imagegen.GeneratedImageRepository
import com.ai.tinymodels.domain.repository.ChatRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

@HiltViewModel
internal class ImageChatHandoffViewModel @Inject constructor(
    private val images: GeneratedImageRepository,
    private val chats: ChatRepository
) : ViewModel() {
    suspend fun attachment(id: String): Pair<Uri, String>? {
        val record = images.get(id) ?: return null
        // The share copy omits the PNG's embedded prompt metadata. The chat
        // will copy the attachment into its own private media on Send.
        return images.shareUri(id) to record.request.prompt
    }

    fun observeBackground(chatId: String) = chats.observeChatWallpaper(chatId)

    suspend fun setBackground(chatId: String, imageId: String?) =
        chats.setChatWallpaper(chatId, imageId)
}

/** Resolve the gallery result through the normal composer attachment path, not an automatic send. */
@Composable
internal fun GeneratedImageComposerHandoff(
    id: String?,
    handoff: ImageChatHandoffViewModel?,
    draft: MutableState<TextFieldValue>,
    onConsumed: () -> Unit,
    onAttachment: (String) -> Unit,
    onMissing: () -> Unit,
) {
    LaunchedEffect(id, handoff) {
        if (id == null || handoff == null) return@LaunchedEffect
        val attachment = try {
            handoff.attachment(id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        onConsumed()
        if (attachment == null) {
            onMissing()
        } else {
            onAttachment(attachment.first.toString())
            if (draft.value.text.isBlank()) draft.value = TextFieldValue(attachment.second)
        }
    }
}
