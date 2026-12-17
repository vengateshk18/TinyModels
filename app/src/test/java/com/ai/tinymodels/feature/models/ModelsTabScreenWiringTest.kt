package com.ai.tinymodels.feature.models

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reads the Models tab sources and checks how the shared feed parts are wired in. */
class ModelsTabScreenWiringTest {
    private fun source(path: String) = File("src/main/java/com/ai/tinymodels/feature/models", path).readText()
    private val screen = source("screens/ModelsTabScreen.kt")

    private fun assertCalls(vararg calls: String) = calls.forEach { assertTrue("ModelsTabScreen uses $it", screen.contains(it)) }
    private fun assertNoLonger(vararg calls: String) = calls.forEach { assertFalse("ModelsTabScreen no longer uses $it", screen.contains(it)) }

    @Test fun theAppBarIsTheSharedFeedBarWithOneFilterAndSortButton() {
        assertCalls(
            "FeedTopBar(",
            "R.string.models_title",
            "FilterSortButton(",
            "ModelsListOptions.filtered(",
            "ModelsListOptions.sorted(",
            "SettingsGearButton(",
            "R.string.settings_import_model",
        )
        assertNoLonger("TopAppBar(", "OutlinedTextField(", "R.drawable.filter_asset", "R.drawable.sort_asset")
    }

    @Test fun browseSearchesTheHubAndDownloadedSearchesLocally() {
        assertCalls(
            "listViewModel.search(",
            "listViewModel.openSearch(",
            "listViewModel.closeSearch(",
            "ModelsListOptions.searchDownloaded(",
            "rememberSaveable",
        )
    }

    @Test fun filterAndSortOpenDraftSheetsThatApplyOnce() {
        assertCalls("FeedOptionsSheet(", "FeedOptionsGroup(", "BrowseFilterDraft(", "applyBrowseOptions(")
        assertTrue(Regex("applyBrowseOptions\\(").findAll(screen).count() == 2)
    }

    @Test fun browseStartsWithTheCollectionsCardInsteadOfTheCarousel() {
        assertCalls("CollectionsEntryCard(", "CollectionCatalog.owners(0)", "PublisherLogo(", "onOpenCollections")
        assertNoLonger("CollectionsSection", "CollectionCard(", "LazyRow(", "models_all_models_title", "uiState.collections")
    }

    @Test fun listsAnimateAndUseTwoColumnsOnWideScreens() {
        assertCalls(
            "LazyVerticalGrid(",
            "BoxWithConstraints",
            "ModelsTabLayout.columns(",
            "GridItemSpan(maxLineSpan)",
            "animateItem()",
        )
        assertNoLonger("LazyColumn(")
    }

    @Test fun everyStateHasAMessageAndAdsAndPagingStayWired() {
        assertCalls(
            "FeedMessage(",
            "FeedAnimation.SEARCHING",
            "FeedAnimation.EMPTY",
            "OfflineState(",
            "ErrorState(",
            "R.string.models_load_more",
            "feedAdFollows(",
            "NativeAdSlot(AdPlacement.ModelsList",
            "NativeAdSlot(AdPlacement.DownloadedModelsList",
        )
    }

    @Test fun downloadedFilesShowTheirPublisherLogo() {
        assertCalls("ModelsTabLayout.publisherOf(", "Icons.AutoMirrored.Filled.InsertDriveFile")
    }

    @Test fun browseCardsShowTheRealPublisherLogo() {
        val card = source("components/ModelBrowseCard.kt")
        assertTrue(card.contains("PublisherLogo("))
        assertFalse(card.contains("RepoAvatar"))
    }

    @Test fun theBrowseViewModelNoLongerLoadsCollections() {
        val viewModel = source("ModelListViewModel.kt")
        assertFalse(viewModel.contains("getBrowseCollections"))
        assertFalse(viewModel.contains("loadCollections"))
        assertFalse(viewModel.contains("isCollectionsLoading"))
    }
}
