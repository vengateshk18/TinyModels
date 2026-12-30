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
            "query = downloadedSearch.query",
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
        )
        assertTrue(source("downloaded/LibraryScreen.kt").contains("NativeAdSlot(AdPlacement.DownloadedModelsList"))
    }

    @Test fun downloadedFilesShowTheirPublisherLogo() {
        val cards = source("downloaded/LibraryCards.kt")
        assertTrue(cards.contains("PublisherLogo("))
        assertTrue("a file from this phone has no publisher", cards.contains("Icons.AutoMirrored.Filled.InsertDriveFile"))
    }

    @Test fun browseCardsShowTheRealPublisherLogo() {
        val card = source("components/ModelBrowseCard.kt")
        assertTrue(card.contains("PublisherLogo("))
        assertFalse(card.contains("RepoAvatar"))
    }

    @Test fun imageBrowsingUsesLocalSearchAndCatalogNavigationButDownloadedKeepsItsOwnList() {
        assertCalls("SingleChoiceSegmentedButtonRow(", "ImageBrowseContent(", "ImageBrowseOptionsSheet(",
            "setImageSearch(", "onImageCatalogDetail", "DownloadedLibraryContent(")
        assertTrue(source("components/ModelBrowseCard.kt").contains("ModelKindChip("))
        val nav = File("src/main/java/com/ai/tinymodels/feature/navigation/TinyModelsApp.kt").readText()
        assertTrue(nav.contains("ImageBrowseModelDetailScreen("))
        assertTrue(nav.contains("route = Routes.IMAGE_CATALOG_DETAIL"))
        assertTrue(nav.contains("Routes.downloadedImageModelDetail(id)"))
    }

    @Test fun imageBrowseUsesDetailsNotListActionsAndDownloadedTextActionsStaySeparate() {
        val cards = source("downloaded/LibraryCards.kt")
        // Chats and pictures start on the page of a model, never from its row.
        for (action in listOf("R.string.models_image_open_studio", "R.string.downloaded_detail_generate", "R.string.downloaded_file_start_chat")) assertFalse(cards.contains(action))
        assertNoLonger("onUseImageModel", "onOpenStudio", "onManageImageModels")
        assertCalls("onImageCatalogDetail")
    }

    @Test fun movingAnAlreadyPrivateCheckpointDoesNotCopyItsBytes() {
        val repo = File("src/main/java/com/ai/tinymodels/data/imagegen/ImageModelRepository.kt").readText()
        val recovery = repo.substringAfter("suspend fun recoverLegacyDownload(").substringBefore("private fun ContentResolver")
        assertFalse(recovery.contains("store.importSingle("))
        assertTrue(recovery.contains("store.linkVerifiedLegacy("))
    }

    @Test fun theBrowseViewModelNoLongerLoadsCollections() {
        val viewModel = source("ModelListViewModel.kt")
        assertFalse(viewModel.contains("getBrowseCollections"))
        assertFalse(viewModel.contains("loadCollections"))
        assertFalse(viewModel.contains("isCollectionsLoading"))
    }
}
