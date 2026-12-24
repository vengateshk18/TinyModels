package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.core.imagegen.ImageGenerationRequest
import com.ai.tinymodels.data.imagegen.GeneratedImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class ImageGalleryTest {
    private fun image(id: String, time: Long) = GeneratedImage(
        id = id, file = File("$id.png"), modelId = "tiny", createdAt = time,
        request = ImageGenerationRequest(prompt = "A sailboat", seed = 31), sizeBytes = 10L,
    )

    @Test fun newestFirstWithStableTiesAndTotalBytes() {
        val gallery = ImageGallerySnapshot(listOf(image("x", 1), image("b", 2), image("a", 2)))
        assertEquals(listOf("a", "b", "x"), gallery.entries.map { it.id })
        assertEquals(30L, gallery.bytes)
    }

    @Test fun staleSelectionCannotDeleteTheNextImage() {
        val snapshot = ImageGallerySnapshot(listOf(image("a", 1), image("b", 2)))
        val selected = snapshot.find("a")
        assertEquals("a", selected?.id)
        val refreshed = ImageGallerySnapshot(listOf(image("b", 2)))
        assertNull(refreshed.find("a"))
        assertNull(refreshed.find(null))
    }

    @Test fun deleteAllConfirmationNeverIncludesNewArrivals() {
        val original = ImageGallerySnapshot(listOf(image("a", 1), image("b", 2)))
        val confirmation = original.deletionIds()
        val refreshed = ImageGallerySnapshot(listOf(image("c", 3), image("b", 2)))
        assertEquals(listOf("b"), refreshed.stillPresent(confirmation))
        assertEquals(emptyList<String>(), refreshed.stillPresent(listOf("a")))
    }
}
