package com.ai.tinymodels.core.ads

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class TopAdPlacementTest {
    private fun screen(path: String) = File("src/main/java/com/ai/tinymodels/feature/$path.kt").readText()

    private fun appearsBefore(source: String, placement: String, content: String) {
        val ad = source.indexOf("AdPlacement.$placement")
        val firstContent = source.indexOf(content)
        assertTrue("$placement must be above $content", ad >= 0 && firstContent > ad)
    }

    @Test fun storageAndDeviceInfoPutAdsBeforePrimaryContent() {
        appearsBefore(screen("storage/StorageScreen"), "Storage", "HeroStorageCard(breakdown")
        appearsBefore(screen("home/DeviceInfoScreen"), "DeviceInfo", "Text(device.deviceName")
    }

    @Test fun benchmarkSetupRunningAndResultsExposeTheirOwnTopAd() {
        val benchmark = screen("benchmark/BenchmarkScreen")
        appearsBefore(benchmark.substringAfter("private fun PickerContent"), "BenchmarkInfo", "HeroCard()")
        val running = benchmark.substringAfter("private fun RunningContent").substringBefore("private fun PhaseTimeline")
        appearsBefore(running, "BenchmarkRunning", "ScoreRing(")
        appearsBefore(benchmark.substringAfter("private fun ResultContent"), "BenchmarkResult", "ScoreRing(")
    }

    @Test fun theLowAdComesFirstOnEveryPageThatHasOne() {
        appearsBefore(screen("tiny/TinyScreen"), "Tiny", "Outfits(chosen")
        val tiny = screen("tiny/TinyScreen")
        assertTrue("outfits, then what the ad opens", tiny.indexOf("Outfits(chosen") < tiny.indexOf("Colours(chosen") && tiny.indexOf("Colours(chosen") < tiny.indexOf("Movement(chosen"))
        appearsBefore(screen("settings/ChatWallpaperScreen"), "ChatBackground", "items(ChatWallpaper.entries")
        appearsBefore(screen("documents/DocumentsScreen"), "Documents", "AddFileButton(")
        appearsBefore(screen("devnotes/DevNotesScreen"), "DevNotes", "Greeting()")
        val setup = screen("games/GameSetupKit").substringAfter("fun GameSetupLayout(")
        appearsBefore(setup, "GameSetup", "SetupHero(tile)")
        appearsBefore(setup.substringAfter("secondary = { wide ->"), "GameSetup", "StepHeader(1")
        val games = screen("games/GamesScreen")
        appearsBefore(games.substringAfter("internal fun GameStatsContent("), "GameActivity", "StatsCard(")
        appearsBefore(games.substringAfter("internal fun GameHistoryContent("), "GameActivity", "FilterChip(")
        appearsBefore(screen("models/screens/CollectionsScreen").substringAfter("private fun CollectionsGrid("), "CollectionsList", "PublisherHeader(")
        appearsBefore(screen("models/downloaded/LibraryScreen"), "ManageModels", "StorageCard(library")
        appearsBefore(screen("models/ImageModelDetailScreen"), "ImageModelDetail", "HeaderCard(info)")
        val guide = screen("server/ServerGuideScreen")
        assertTrue("one for each section", guide.indexOf("key(page) { ad() }") in 0 until guide.indexOf("GuidePage.SETUP -> GuideSetup("))
    }

    private fun endsWithBigAd(source: String, placement: String, lastContent: String) {
        val ad = source.lastIndexOf("NativeAdSlot(AdPlacement.$placement")
        assertTrue("$placement must follow $lastContent", ad > source.lastIndexOf(lastContent) && lastContent in source)
    }

    @Test fun longPagesEndWithABigAdToo() {
        endsWithBigAd(screen("tiny/TinyScreen").substringBefore("private fun Stage("), "Tiny", "Movement(chosen")
        endsWithBigAd(screen("devnotes/DevNotesScreen").substringBefore("private fun Greeting("), "DevNotes", "NoteCard(note")
        val background = screen("settings/ChatWallpaperScreen")
        assertTrue("lastAd = { NativeAdSlot(AdPlacement.ChatBackground" in background)
        assertTrue(background.indexOf("{ lastAd() }") > background.indexOf("items(ChatWallpaper.entries.filterNot"))
        endsWithBigAd(screen("games/GameSetupKit").substringAfter("fun GameSetupLayout(").substringBefore("StartBar(enabled"), "GameSetup", "HowToPlayCard(tile, rules)")
        endsWithBigAd(screen("models/ImageModelDetailScreen").substringBefore("LicenseTextDialog("), "ImageModelDetail", "GenerationSettingsCard(it)")
        endsWithBigAd(screen("imagegen/DownloadedImageModelDetailScreen"), "DownloadedImageModel", "DetailPart.SOURCE ->")
    }

    @Test fun serverGamesAndStudioStartWithALowAd() {
        appearsBefore(screen("server/AppServerScreen"), "ServerDetail", "hero(); connection()")
        val games = screen("games/GamesScreen").substringAfter("item(key = \"hero-record\")")
        assertTrue("below Tiny's card, above the record", Regex("GamesHero\\([^)]*\\)?\\)\\s+TopAd\\(AdPlacement\\.GamesList").findAll(games).count() == 2)
        appearsBefore(screen("imagegen/ImageStudioModels").substringAfter("internal fun StudioHub("), "ImageModelList", "StudioMotionHero(")
    }
}
