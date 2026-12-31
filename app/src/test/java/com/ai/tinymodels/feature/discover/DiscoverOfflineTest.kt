package com.ai.tinymodels.feature.discover

import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.feed.FeedAnimation
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverOfflineTest {
    @Test
    fun `an empty feed tells being offline apart from having nothing`() {
        assertEquals(FeedAnimation.OFFLINE, DiscoverFeedMessage.OFFLINE_EMPTY.animation)
        assertTrue((DiscoverFeedMessage.entries - DiscoverFeedMessage.OFFLINE_EMPTY).all { it.animation == FeedAnimation.EMPTY })
    }

    @Test
    fun `a paper or post without a connection shows what is saved, or says that nothing is`() {
        assertEquals(OfflineDetail.NOTHING_SAVED, offlineDetail(online = false, hasEntry = false, isBlog = false, hasArticle = false))
        assertEquals(OfflineDetail.SAVED, offlineDetail(online = false, hasEntry = true, isBlog = false, hasArticle = false))
        assertEquals("A post is more than its title", OfflineDetail.PREVIEW_ONLY, offlineDetail(online = false, hasEntry = true, isBlog = true, hasArticle = false))
        assertEquals(OfflineDetail.SAVED, offlineDetail(online = false, hasEntry = true, isBlog = true, hasArticle = true))
        assertEquals(null, offlineDetail(online = true, hasEntry = false, isBlog = true, hasArticle = false))
    }

    @Test
    fun `the banner says what can still be read`() {
        assertEquals(R.string.discover_offline_saved, OfflineDetail.SAVED.message)
        assertEquals(R.string.discover_offline_empty, OfflineDetail.PREVIEW_ONLY.message)
        assertEquals(R.string.discover_offline_empty, OfflineDetail.NOTHING_SAVED.message)
    }

    @Test
    fun `every reading screen has Tiny for the time without a connection`() {
        for (file in listOf("ArticleReaderScreen.kt", "PaperPdfScreen.kt")) {
            val code = File("src/main/java/com/ai/tinymodels/feature/discover/$file").readText()
            assertTrue(file, "FeedAnimation.OFFLINE" in code)
        }
        val list = File("src/main/java/com/ai/tinymodels/feature/discover/DiscoverScreen.kt").readText()
        val paper = File("src/main/java/com/ai/tinymodels/feature/discover/PaperDetailScreen.kt").readText()
        assertTrue("The list and the paper use the same banner", "OfflineBanner(" in list && "OfflineBanner(" in paper)
    }
}
