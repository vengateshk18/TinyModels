package com.ai.tinymodels.feature.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.input.TextFieldValue
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.DefaultDispatcherProvider
import com.ai.tinymodels.core.database.TinyModelsDatabase
import com.ai.tinymodels.core.imagegen.ImageGenerationRequest
import com.ai.tinymodels.data.imagegen.GeneratedImage
import com.ai.tinymodels.data.imagegen.GeneratedImageRepository
import com.ai.tinymodels.data.repository.ChatActivityCipher
import com.ai.tinymodels.data.repository.ChatRepositoryImpl
import com.ai.tinymodels.feature.chat.components.ChatInputBar
import com.ai.tinymodels.feature.chat.model.GenerationState
import com.ai.tinymodels.feature.imagegen.GeneratedImageComposerHandoff
import com.ai.tinymodels.feature.imagegen.ImageChatHandoffViewModel
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class ChatGeneratedImageHandoffTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: TinyModelsDatabase
    private lateinit var images: GeneratedImageRepository
    private lateinit var handoff: ImageChatHandoffViewModel
    private lateinit var generated: GeneratedImage
    private var attachmentFromComposer: Uri? = null

    @Before fun seedRealGallery() {
        db = Room.inMemoryDatabaseBuilder(context, TinyModelsDatabase::class.java).build()
        val cipher = ChatActivityCipher()
        images = GeneratedImageRepository(context, db.generatedImageDao(), cipher)
        handoff = ImageChatHandoffViewModel(images, ChatRepositoryImpl(db.chatDao(), DefaultDispatcherProvider(), cipher, images))
        val dir = context.cacheDir.resolve("imagegen-tmp").apply { mkdirs() }
        val png = File.createTempFile("render-", ".png", dir)
        Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).useBitmap { bitmap ->
            png.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        }
        generated = runBlocking { images.save("fixture", ImageGenerationRequest("A moonlit mountain", width = 64, height = 64), png) }
    }

    @After fun removeOnlyTestData() {
        try {
            if (::generated.isInitialized) runBlocking { images.delete(generated.id) }
            attachmentFromComposer?.let { context.contentResolver.delete(it, null, null) }
        } finally {
            if (::db.isInitialized) db.close()
        }
    }

    @Test fun plusMenuHandoffIsConsumedOnceAndUsesTheNormalPhotoSendAction() {
        var opened = 0
        var attachmentConsumes by mutableIntStateOf(0)
        var handoffConsumes = 0
        var sentText: String? = null
        var supportsVision by mutableStateOf(false)
        var pendingId by mutableStateOf<String?>(null)
        var pendingAttachment by mutableStateOf<String?>(null)
        val draft = mutableStateOf(TextFieldValue("What shapes do you see?"))
        compose.setContent {
            MaterialTheme {
                GeneratedImageComposerHandoff(
                    id = pendingId,
                    handoff = handoff,
                    draft = draft,
                    onConsumed = { handoffConsumes++; pendingId = null },
                    onAttachment = { pendingAttachment = it },
                    onMissing = { error("The saved fixture should be available") },
                )
                Box(Modifier.fillMaxWidth()) {
                    ChatInputBar(
                        generation = GenerationState.IDLE,
                        canSend = true,
                        onSend = { message, image -> sentText = message; attachmentFromComposer = image },
                        onStop = {},
                        supportsVision = supportsVision,
                        generatedAttachment = pendingAttachment,
                        onGeneratedAttachmentConsumed = { attachmentConsumes++; pendingAttachment = null },
                        onOpenImageStudio = { opened++; pendingId = generated.id },
                        draft = draft,
                    )
                }
            }
        }

        with(compose) {
            onNodeWithContentDescription(text(R.string.chat_options_content_description)).performClick()
            onNodeWithText(text(R.string.image_entry_studio)).assertIsEnabled().performClick()
            waitUntil(5_000) { attachmentConsumes == 1 }
            onNodeWithContentDescription(text(R.string.chat_remove_photo_content_description)).assertIsEnabled()
            onNodeWithText(text(R.string.chat_attach_photo_unavailable)).assertExists()
            onNodeWithContentDescription(text(R.string.chat_send_content_description)).assertIsNotEnabled()
            runOnIdle {
                assertEquals("What shapes do you see?", draft.value.text)
                assertEquals(1, opened)
                assertEquals(1, handoffConsumes)
                assertTrue(sentText == null)
                supportsVision = true
            }
            onNodeWithText(text(R.string.chat_photo_attached)).assertExists()
            onNodeWithContentDescription(text(R.string.chat_send_content_description)).assertIsEnabled().performClick()
            onNodeWithContentDescription(text(R.string.chat_remove_photo_content_description)).assertDoesNotExist()
            runOnIdle {
                assertEquals("What shapes do you see?", sentText)
                assertEquals(1, attachmentConsumes)
                assertEquals(1, handoffConsumes)
                assertTrue(draft.value.text.isEmpty())
            }
        }

        val uri = requireNotNull(attachmentFromComposer)
        assertEquals("content", uri.scheme)
        runBlocking { images.delete(generated.id) }
        assertFalse(generated.file.exists())
        val exported = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        assertFalse(exported.toString(Charsets.ISO_8859_1).contains("TinyModels\u0000"))
        requireNotNull(BitmapFactory.decodeByteArray(exported, 0, exported.size)).useBitmap {
            assertEquals(64, it.width)
            assertEquals(64, it.height)
        }
    }

    private fun text(id: Int) = context.getString(id)

    private inline fun Bitmap.useBitmap(block: (Bitmap) -> Unit) {
        try { block(this) } finally { recycle() }
    }
}
