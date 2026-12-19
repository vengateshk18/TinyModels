package com.ai.tinymodels.feature.imagegen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ai.tinymodels.R
import com.ai.tinymodels.core.database.TinyModelsDatabase
import com.ai.tinymodels.core.imagegen.ImageGenerationRequest
import com.ai.tinymodels.data.imagegen.GeneratedImage
import com.ai.tinymodels.data.imagegen.GeneratedImageRepository
import com.ai.tinymodels.data.repository.ChatActivityCipher
import java.io.File
import java.nio.file.Files
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class ImageGallerySemanticsAndRotationTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var workspace: File
    private lateinit var db: TinyModelsDatabase
    private lateinit var images: GeneratedImageRepository
    private val exported = java.util.concurrent.atomic.AtomicReference<ByteArray?>(null)
    private lateinit var viewModel: ImageGalleryViewModel

    @Before fun createGallery() {
        workspace = Files.createTempDirectory(context.cacheDir.toPath(), "gallery-test-").toFile()
        db = Room.inMemoryDatabaseBuilder(context, TinyModelsDatabase::class.java).build()
        images = GeneratedImageRepository(
            workspace.resolve("data"), workspace.resolve("cache"), db.generatedImageDao(),
            ChatActivityCipher { SecretKeySpec(ByteArray(32) { 7 }, "AES") },
            phoneAlbum = { png, _ -> exported.set(png.readBytes()) },
        ) { error("These tests never share artwork") }
        viewModel = ImageGalleryViewModel(images)
    }

    @After fun tearDown() {
        if (::viewModel.isInitialized) viewModel.viewModelScope.cancel()
        if (::db.isInitialized) db.close()
        if (::workspace.isInitialized) workspace.deleteRecursively()
    }

    @Test fun decodedTileIsOneClickableImageNamedByItsPrompt() {
        val item = save("A lighthouse in sea fog")
        compose.setContent {
            MaterialTheme {
                ImageGalleryScreen(onBack = {}, onRegenerate = {}, onUseInChat = {}, viewModel = viewModel)
            }
        }

        val description = "${text(R.string.image_gallery_prompt)}: ${item.request.prompt}"
        val preview = hasContentDescription(description) and
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image)
        compose.waitUntil(5_000) { compose.onAllNodes(preview).fetchSemanticsNodes().size == 1 }
        compose.onNode(preview)
            .assertHasClickAction()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
            .performClick()
        compose.onNodeWithText(text(R.string.image_gallery_detail)).assertExists()
    }

    @Test fun galleryDetailSavesTheSelectedImageWithoutItsPrivateRecipe() {
        val item = save("private gallery test")
        compose.setContent {
            MaterialTheme { ImageGalleryScreen({}, {}, {}, viewModel = viewModel) }
        }
        val tile = hasContentDescription("${text(R.string.image_gallery_prompt)}: ${item.request.prompt}") and
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image)
        compose.waitUntil(5_000) { compose.onAllNodes(tile).fetchSemanticsNodes().size == 1 }
        compose.onNode(tile).performClick()
        val save = hasText(text(R.string.image_result_save)) and isEnabled()
        compose.waitUntil(5_000) { compose.onAllNodes(save).fetchSemanticsNodes().size == 1 }
        compose.onNode(save).performScrollTo().performClick()
        compose.waitUntil(5_000) { exported.get() != null }
        val bytes = checkNotNull(exported.get())
        assertFalse(bytes.contentEquals(item.file.readBytes()))
        val bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        try {
            assertEquals(64, bitmap.width)
            assertEquals(Color.BLUE, bitmap.getPixel(0, 0))
        } finally {
            bitmap.recycle()
        }
    }

    @Test fun rotationRetainsTheOriginalDeleteConfirmationAndKeepsNewArrivals() {
        val item = save("A lighthouse in sea fog")
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            MaterialTheme {
                ImageGalleryScreen(onBack = {}, onRegenerate = {}, onUseInChat = {}, viewModel = viewModel)
            }
        }

        compose.waitUntil(5_000) { viewModel.snapshot?.find(item.id) != null }
        compose.onNodeWithContentDescription(text(R.string.image_gallery_all)).performClick()
        compose.onNodeWithText(text(R.string.image_gallery_delete_title)).assertExists()
        val newImage = save("A sailboat under the moon")
        compose.waitUntil(5_000) { viewModel.snapshot?.find(newImage.id) != null }
        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText(text(R.string.image_gallery_delete_title)).assertExists()
        compose.onNodeWithText(context.getString(R.string.image_gallery_delete_body, 1)).assertExists()
        compose.onNodeWithText(text(R.string.common_delete)).performClick()
        compose.waitUntil(5_000) { viewModel.snapshot?.find(item.id) == null }
        compose.runOnIdle { assertEquals(listOf(newImage.id), viewModel.snapshot?.deletionIds()) }
        assertFalse(item.file.exists())
        assertTrue(newImage.file.exists())
    }

    private fun save(prompt: String): GeneratedImage {
        val staging = workspace.resolve("cache/imagegen-tmp").apply { mkdirs() }
        val png = File.createTempFile("render-", ".png", staging)
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.BLUE)
            png.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
        return runBlocking { images.save("fixture", ImageGenerationRequest(prompt, width = 64, height = 64), png) }
    }

    private fun text(id: Int) = context.getString(id)
}
