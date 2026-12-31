package com.ai.tinymodels.core.ads

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression checks for placements, which must not depend on an ad actually filling. */
class AdScreenWiringTest {
    @Test fun `chat room does not mount a banner`() {
        val chat = source("feature/chat/ChatRoomScreen.kt")
        assertFalse("The chat banner is disabled for now", Regex("""\bChatBanner\s*\(""").containsMatchIn(chat))
    }

    @Test fun `tools keep their ad after their content`() {
        val tools = source("feature/chat/tools/ChatToolsScreen.kt")
        val import = tools.indexOf("item(key = \"import\")")
        assertTrue(import >= 0 && tools.indexOf("AdPlacement.Tools") > import)
    }

    @Test fun `the low ad keeps its room so nothing below it jumps`() {
        val slot = source("core/ads/NativeAdSlot.kt")
        assertTrue(slot.contains("low && lease.awaited"))
        assertTrue("A failed request gives the room back", slot.contains("onAdFailedToLoad(error: LoadAdError) = lease.failed()"))
        val row = File("src/main/res/layout/native_ad_low.xml").readText()
        for (part in listOf("label", "icon", "headline", "body", "action")) assertTrue(part, row.contains("@+id/native_ad_$part"))
    }

    @Test fun `native ad ownership must not depend on being resumed`() {
        val slot = source("core/ads/NativeAdSlot.kt")
        val beforeEffect = slot.substringBefore("DisposableEffect(")
        assertFalse("Pausing should never return before the creative's owner",
            Regex("""if .*(nativeRequestAllowed|RESUMED).*return$""", RegexOption.MULTILINE).containsMatchIn(beforeEffect))
    }

    @Test fun `a changed native ad owner gets a fresh Android view`() {
        val slot = source("core/ads/NativeAdSlot.kt")
        assertTrue(slot.substringBefore("lease.creative.collectAsState()").contains("key(lease)"))
    }

    @Test fun `a suspended ad does not retain an old grant across privacy changes`() {
        val slot = source("core/ads/NativeAdSlot.kt")
        assertTrue(slot.substringAfter("AdsSdk.awaitInitialization").substringBefore("AdLoader.Builder").contains("isCurrent"))
        assertTrue(slot.substringAfter(".forNativeAd").substringBefore("lease.received").contains("isCurrent"))
    }

    @Test fun `ad freshness uses device elapsed time including sleep`() {
        assertTrue(source("core/ads/NativeAdSlot.kt").contains("SystemClock::elapsedRealtime"))
    }

    @Test fun `appearance uses the shared native ad slot`() {
        val slot = source("core/ads/NativeAdSlot.kt")
        assertTrue(slot.contains("NativeAdSlot(AdPlacement.Appearance"))
    }

    @Test fun `font uses its own placement through the shared native slot`() {
        val slot = source("core/ads/NativeAdSlot.kt")
            .substringAfter("fun FontNativeAd()", "").substringBefore("}")
        assertTrue("Reuse the consent-gated native loader", "NativeAdSlot(AdPlacement.Font)" in slot)
        assertTrue("Use the font ad unit", "Font(BuildConfig.AD_FONT)" in source("core/ads/AdPlacement.kt"))
    }

    @Test fun `each chat settings detail has one distinct native ad after its controls`() {
        val ui = source("feature/settings/ChatPreferencesScreen.kt")
        val placements = source("core/ads/AdPlacement.kt")
        val screens = listOf(
            Triple("ChatThinking", "ChatThinkingDisplay", "AD_CHAT_THINKING_DISPLAY"),
            Triple("ChatSearch", "ChatWebSearch", "AD_CHAT_WEB_SEARCH"),
            Triple("ChatPerformance", "ChatModelPerformance", "AD_CHAT_MODEL_PERFORMANCE")
        )
        for ((screen, placement, unit) in screens) {
            val entry = ui.substringAfter("fun ${screen}Screen(", "").substringBefore("private fun ${screen}Content(")
            val content = ui.substringAfter("private fun ${screen}Content(", "").substringBefore("\n@Composable")
            assertTrue("$screen uses its own native ad", "NativeAdSlot(AdPlacement.$placement," in entry)
            assertTrue("$screen puts the ad in the footer", "footer = ad" in content)
            assertTrue("$placement uses $unit", "$placement(BuildConfig.$unit)" in placements)
        }
        val detail = ui.substringAfter("private fun ChatDetailPage(", "")
        assertTrue("Page footer follows all settings", Regex("content\\(\\)\\s+footer\\(\\)").containsMatchIn(detail))
    }

    @Test fun `only a direct server start can show its preloaded ad`() {
        val screen = source("feature/server/AppServerScreen.kt")
        val permissions = screen.substringAfter("val permissionLauncher").substringBefore("ServerPanel(")
        assertTrue(permissions.contains("start?.invoke()"))
        assertFalse(permissions.contains("showStartAd"))
        assertTrue(screen.contains("if (start()) showStartAd()"))
    }

    @Test fun `server starts without ad eligibility do not affect the impression cadence`() {
        val startAction = source("core/ads/ServerStartAd.kt").substringAfter("return showAtStart@{")
        val gate = startAction.indexOf("if (!canUseAd()) return@showAtStart")
        val counter = startAction.indexOf("InterstitialCadence.nextServerStart")
        assertTrue("Check current consent, network, and lifecycle before counting the start", gate >= 0 && gate < counter)
    }

    @Test fun `a configuration change shares one consent update without retaining an activity`() {
        val consent = source("core/ads/AdConsent.kt")
        assertFalse("Activity instance keys break continuity", consent.contains("WeakHashMap<Activity"))
        assertTrue("Consent must survive configuration changes", consent.contains("viewModelStoreOwner"))
    }

    @Test fun `consent update errors consult UMP rather than an app cache`() {
        val failure = source("core/ads/AdConsent.kt")
            .substringAfter("Consent update failed").substringBefore("private fun loadConsentForm")
        assertTrue("Consult UMP after an update error", failure.contains("information.canRequestAds()"))
    }

    @Test fun `image content screens use separate native ads and progress stays ad free`() {
        val placements = source("core/ads/AdPlacement.kt")
        val gallery = source("feature/imagegen/ImageGalleryScreen.kt")
        val preview = source("feature/imagegen/ImageDetailScreen.kt")
        val studio = source("feature/imagegen/ImageStudioScreen.kt")
        assertTrue(placements.contains("ImageGallery(BuildConfig.AD_IMAGE_GALLERY)"))
        assertTrue(placements.contains("ImageGalleryPreview(BuildConfig.AD_IMAGE_GALLERY_PREVIEW)"))
        assertTrue(placements.contains("ImageResult(BuildConfig.AD_IMAGE_RESULT)"))
        assertFalse(placements.contains("BuildConfig.AD_IMAGE_GEN_ANIMATION"))

        val grid = gallery.substringAfter("GalleryScreen.Grid ->")
        assertTrue(grid.indexOf("AdPlacement.ImageGallery") > grid.indexOf("itemsIndexed(snapshot.entries"))
        assertTrue(grid.contains("snapshot.entries.size >= 4"))

        val previewBody = preview.substringAfter("internal fun ImageDetailScreen(")
        assertTrue(previewBody.indexOf("AdPlacement.ImageGalleryPreview") > previewBody.indexOf("R.string.common_delete"))
        assertTrue(previewBody.contains("eligible = previewAdActive && present.value && !busy"))

        val result = studio.substringAfter("private fun ResultPanel(")
        assertTrue(result.indexOf("AdPlacement.ImageResult") > result.indexOf("ImageReportButton("))
        assertTrue(result.contains("eligible = resultAdActive && availability.canUseArtwork"))
    }

    @Test fun `leaving a result closes it before the ad and play again never shows one`() {
        val exit = source("core/ads/ExitAd.kt").substringAfter("return leave@{")
        assertTrue("The tap takes effect before the ad", exit.indexOf("exit()") in 0 until exit.indexOf("ad.show("))
        val kit = source("feature/games/GameUiKit.kt")
        assertTrue(kit.substringAfter("fun GameScaffold(").substringBefore("fun GameSetup(").contains("ExitBreak.GameResult"))
        assertTrue(source("feature/games/GameResult.kt").contains("Button(onPlayAgain"))
        val xo = source("feature/games/XoScreen.kt")
        assertTrue(xo.contains("ExitBreak.GameResult"))
        assertTrue(xo.contains("GameResult("))
    }

    @Test fun `every game tells the scaffold when its result is showing`() {
        for (screen in listOf("ConnectFour", "Words", "Riddles", "TwentyQuestions", "PaperQuiz")) {
            val call = source("feature/games/${screen}Screen.kt").substringAfter("GameScaffold(").substringBefore(") {")
            assertTrue(screen, call.contains("finished = "))
        }
    }

    @Test fun `benchmark and finished image exits have their own full screen ads`() {
        assertTrue(source("feature/benchmark/BenchmarkScreen.kt").contains("ExitBreak.BenchmarkResult"))
        val studio = source("feature/imagegen/ImageStudioScreen.kt")
        assertTrue(studio.contains("ExitBreak.FinishedImage"))
        assertTrue("Chat is never interrupted", studio.substringBefore("ExitBreak.FinishedImage")
            .substringAfterLast("val finishedImage").contains("!fromChat"))
    }

    @Test fun `lists that open something keep their ad after their content`() {
        val games = source("feature/games/GamesScreen.kt")
        val hub = games.substringAfter("internal fun GamesScreen(").substringBefore("private fun GamesHero(")
        val catalog = hub.indexOf("items(rows")
        assertTrue(catalog >= 0 && hub.indexOf("NativeAdSlot(AdPlacement.GamesList") > catalog)
        val studio = source("feature/imagegen/ImageStudioScreen.kt")
        assertTrue(studio.indexOf("AdPlacement.ImageBenchmark") > studio.indexOf("BenchmarkPanel(model, vm)"))
        assertTrue(source("feature/chat/ChatTabScreen.kt").contains("AdPlacement.ChatList"))
    }

    @Test fun `every full screen break has its own place`() {
        assertTrue(source("feature/discover/ArticleReaderScreen.kt").contains("ExitBreak.FinishedReading"))
        assertTrue(source("feature/discover/PaperPdfScreen.kt").contains("ExitBreak.FinishedReading"))
        for (screen in listOf("DailyChallenge", "DailyChess")) assertTrue(source("feature/daily/${screen}Screen.kt").contains("ExitBreak.SolvedPuzzle"))
        assertTrue("The image speed test counts as a benchmark", source("feature/imagegen/ImageStudioScreen.kt").contains("ExitBreak.BenchmarkResult"))
    }

    @Test fun `every game has one hint button that names its price and opens the ad itself`() {
        val button = source("core/ads/RewardButton.kt")
        assertTrue("The price is on the button", button.contains("R.string.native_ad_label"))
        assertFalse("Nothing comes between the tap and the ad", button.contains("Dialog("))
        for (screen in listOf("games/Chess", "games/Xo", "games/ConnectFour", "games/Words", "games/Riddles", "games/TwentyQuestions", "games/PaperQuiz",
            "daily/DailyChallenge", "daily/DailyChess")) {
            assertTrue(screen, Regex("""RewardButton\(RewardUnit\.\w+, stringResource\(R\.string\.riddles_hint\)""").containsMatchIn(source("feature/${screen}Screen.kt")))
        }
        assertTrue(source("feature/settings/ChatWallpaperScreen.kt").contains("RewardUnit.ChatBackground"))
    }

    @Test fun `an extra is free only while testing`() {
        for (ads in listOf(true, false)) for (online in listOf(true, false)) {
            assertEquals(if (online) RewardPrice.AD else RewardPrice.NEEDS_INTERNET, rewardPrice(debugBuild = false, adsEnabled = ads, online = online))
        }
        assertEquals(RewardPrice.FREE_FOR_TESTING, rewardPrice(debugBuild = true, adsEnabled = false, online = false))
        assertEquals("Test ads can be tried in debug too", RewardPrice.AD, rewardPrice(debugBuild = true, adsEnabled = true, online = true))
    }

    private fun source(path: String): String =
        File("src/main/java/com/ai/tinymodels", path).readText()
}
