package com.ai.tinymodels.feature.models

import androidx.compose.ui.unit.dp
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFilter
import com.ai.tinymodels.feature.models.screens.BrowseFilterDraft
import com.ai.tinymodels.feature.models.screens.BrowseView
import com.ai.tinymodels.feature.models.screens.DownloadedView
import com.ai.tinymodels.feature.models.screens.FeedCell
import com.ai.tinymodels.feature.models.screens.ModelsTabLayout
import com.ai.tinymodels.feature.models.screens.TabSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsTabLayoutTest {

    @Test fun phonesGetOneColumnAndWideWindowsTwo() {
        assertEquals(1, ModelsTabLayout.columns(360.dp))
        assertEquals(1, ModelsTabLayout.columns(599.dp))
        assertEquals(2, ModelsTabLayout.columns(600.dp))
        assertEquals(2, ModelsTabLayout.columns(1280.dp))
    }

    @Test fun browseShowsTheSearchingMessageOnlyUntilModelsArrive() {
        assertEquals(BrowseView.LOADING, browse(loading = true, models = 0))
        assertEquals(BrowseView.LIST, browse(loading = true, models = 3))
        assertEquals(BrowseView.LIST, browse(models = 3))
    }

    @Test fun offlineAndErrorsReplaceTheList() {
        assertEquals(BrowseView.OFFLINE, browse(offline = true, failed = true, models = 3))
        assertEquals(BrowseView.ERROR, browse(failed = true, models = 3))
    }

    @Test fun anEmptyCatalogAndASearchWithNoMatchesAreToldApart() {
        assertEquals(BrowseView.EMPTY, browse(models = 0, query = " "))
        assertEquals(BrowseView.NO_MATCH, browse(models = 0, query = "qwen"))
    }

    @Test fun downloadedIsEmptyOnlyWhenNothingIsDownloadedOrDownloading() {
        assertEquals(DownloadedView.EMPTY, ModelsTabLayout.downloadedView(files = 0, matches = 0, downloads = 0, query = ""))
        assertEquals(DownloadedView.EMPTY, ModelsTabLayout.downloadedView(files = 0, matches = 0, downloads = 0, query = "qwen"))
        assertEquals(DownloadedView.LIST, ModelsTabLayout.downloadedView(files = 0, matches = 0, downloads = 1, query = ""))
        assertEquals(DownloadedView.LIST, ModelsTabLayout.downloadedView(files = 2, matches = 1, downloads = 0, query = "qwen"))
        assertEquals(DownloadedView.NO_MATCH, ModelsTabLayout.downloadedView(files = 2, matches = 0, downloads = 1, query = "qwen"))
    }

    @Test fun anAdFollowsEveryFourthItemAsItsOwnFullWidthCell() {
        val cells = ModelsTabLayout.feedCells(listOf("a", "b", "c", "d", "e", "f", "g", "h", "i"))
        assertEquals(
            listOf(
                FeedCell.Item(0, "a"), FeedCell.Item(1, "b"), FeedCell.Item(2, "c"), FeedCell.Item(3, "d"),
                FeedCell.Ad(3),
                FeedCell.Item(4, "e"), FeedCell.Item(5, "f"), FeedCell.Item(6, "g"), FeedCell.Item(7, "h"),
                FeedCell.Ad(7),
                FeedCell.Item(8, "i"),
            ),
            cells,
        )
        assertEquals("ad-3", FeedCell.Ad(3).key)
        assertTrue(ModelsTabLayout.feedCells(emptyList<String>()).isEmpty())
    }

    @Test fun adsLandBetweenFullRowsInTwoColumns() {
        val cells = ModelsTabLayout.feedCells((0 until 16).toList())
        assertEquals(4, cells.count { it is FeedCell.Ad })
        var itemsBefore = 0
        for (cell in cells) {
            if (cell is FeedCell.Ad) assertEquals(0, itemsBefore % 2) else itemsBefore++
        }
    }

    @Test fun theCollectionsCardHidesWhileSearching() {
        assertTrue(ModelsTabLayout.showCollections(searchOpen = false, query = ""))
        assertFalse(ModelsTabLayout.showCollections(searchOpen = true, query = ""))
        assertFalse(ModelsTabLayout.showCollections(searchOpen = false, query = "gemma"))
    }

    @Test fun downloadedFilesHaveAPublisherOnlyWhenTheModelIdHasAnOwner() {
        assertEquals("Qwen", ModelsTabLayout.publisherOf(file("Qwen/Qwen3-0.6B-GGUF")))
        assertNull(ModelsTabLayout.publisherOf(file("my-local-model")))
        assertNull(ModelsTabLayout.publisherOf(file("/odd")))
        assertNull(ModelsTabLayout.publisherOf(file("gemma/3n", imported = true)))
    }

    @Test fun theFilterDraftTogglesTagsAndResetsToAllWithNoTag() {
        val draft = BrowseFilterDraft(ModelFilter.GGUF, "license:mit")
        assertEquals(BrowseFilterDraft(ModelFilter.GGUF, null), draft.withTag("license:mit"))
        assertEquals(BrowseFilterDraft(ModelFilter.GGUF, "gguf"), draft.withTag("gguf"))
        assertEquals(BrowseFilterDraft(ModelFilter.GGUF, null), draft.withTag(null))
        assertEquals(BrowseFilterDraft(ModelFilter.LITERTLM, "license:mit"), draft.withFilter(ModelFilter.LITERTLM))
        assertEquals(BrowseFilterDraft(ModelFilter.ALL, null), draft.reset())
    }

    @Test fun tagChoicesMergeLibrariesTasksLicensesLanguagesAndOtherTags() {
        val choices = ModelsTabLayout.tagChoices(
            mapOf(
                "library" to listOf("gguf", "transformers"),
                "pipeline_tag" to listOf("text-generation", "gguf"),
                "license" to listOf("mit", "license:apache-2.0"),
                "language" to (1..12).map { "lang$it" },
                "other" to (1..12).map { "other$it" },
            )
        )
        assertEquals(listOf("gguf", "transformers", "text-generation", "license:mit", "license:apache-2.0"), choices.take(5))
        assertEquals(10, choices.count { it.startsWith("lang") })
        assertEquals(10, choices.count { it.startsWith("other") })
        assertEquals(choices.distinct(), choices)
        assertTrue(ModelsTabLayout.tagChoices(emptyMap()).isEmpty())
    }

    @Test fun closingTheDownloadedSearchClearsItsQuery() {
        val typed = TabSearch().opened().typed("qwen")
        assertEquals(TabSearch(open = true, query = "qwen"), typed)
        assertEquals(TabSearch(), typed.closed())
    }

    private fun browse(
        loading: Boolean = false,
        offline: Boolean = false,
        failed: Boolean = false,
        models: Int,
        query: String = "",
    ) = ModelsTabLayout.browseView(loading = loading, offline = offline, failed = failed, models = models, query = query)

    private fun file(modelId: String, imported: Boolean = false) =
        DownloadedModelFile(modelId, "model.gguf", FileDownloadStatus.DOWNLOADED, 1L, "/x", null, isImported = imported)
}
