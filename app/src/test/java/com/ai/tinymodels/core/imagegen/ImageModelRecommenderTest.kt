package com.ai.tinymodels.core.imagegen

import com.ai.tinymodels.core.imagegen.ImageModelBadge.BEST_FOR_DEVICE
import com.ai.tinymodels.core.imagegen.ImageModelBadge.BEST_QUALITY
import com.ai.tinymodels.core.imagegen.ImageModelBadge.FASTEST
import com.ai.tinymodels.core.imagegen.ImageModelBadge.LIGHTEST
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageModelRecommenderTest {
    private fun ids(list: List<ImageModelRecommendation>) = list.map { it.manifest.id }
    private fun List<ImageModelRecommendation>.badges(id: String) = single { it.manifest.id == id }.badges

    @Test fun anEightGigabytePhoneGetsTheBestFastDownloadFirstAndKeepsSlowModelsOutOfTheTopSpot() {
        // An 8 GB phone reports roughly 7.4 GiB of total memory.
        val list = ImageModelRecommender.recommend(totalRamMb = 7_600)

        assertEquals(ImageModelCatalog.DREAMSHAPER_LCM_ID, list.first().manifest.id)
        assertEquals(setOf(BEST_FOR_DEVICE), list.first().badges)
        assertTrue(list.all { it.fits })
        // SDXS is both the fastest and the smallest download, so it carries one badge only.
        assertEquals(setOf(FASTEST), list.badges(ImageModelCatalog.SDXS_ID))
        assertEquals(emptySet<ImageModelBadge>(), list.badges(ImageModelCatalog.TINY_SD_ID))
        assertEquals(emptySet<ImageModelBadge>(), list.badges(ImageModelCatalog.SD15_ID))
        assertEquals(ImageModelCatalog.entries.map { it.id }.toSet(), ids(list).toSet())
    }

    @Test fun aSixGigabytePhoneIsRecommendedTheTinyModelAndSeesWhatNeedsMoreMemory() {
        // A 6 GB phone reports roughly 5.5 GiB of total memory.
        val list = ImageModelRecommender.recommend(totalRamMb = 5_632)

        assertEquals(ImageModelCatalog.TINY_SD_ID, list.first().manifest.id)
        assertEquals(setOf(BEST_FOR_DEVICE), list.first().badges)
        assertEquals(listOf(true), list.filter { it.fits }.map { it.fits })
        val blocked = list.drop(1)
        assertTrue(blocked.none { it.fits || it.badges.isNotEmpty() })
        assertEquals(blocked.sortedBy { it.manifest.minRamMb }.map { it.manifest.id }, ids(blocked))
    }

    @Test fun aPhoneThatFitsNothingGetsNoBadgesAndTheSmallestRequirementFirst() {
        val list = ImageModelRecommender.recommend(totalRamMb = 3_700)

        assertTrue(list.none { it.fits || it.badges.isNotEmpty() })
        assertEquals(list.sortedBy { it.manifest.minRamMb }.map { it.manifest.id }, ids(list))
    }

    @Test fun bestQualityIsOnlyShownWhenItDiffersFromTheTopPick() {
        val list = ImageModelRecommender.recommend(totalRamMb = 12_000)
        assertEquals(1, list.count { BEST_FOR_DEVICE in it.badges })
        assertTrue(list.none { BEST_FOR_DEVICE in it.badges && BEST_QUALITY in it.badges })
        assertTrue(list.none { it.badges.size > 1 })
    }

    @Test fun everyCatalogModelDownloadsInsideTheApp() {
        val list = ImageModelRecommender.recommend(totalRamMb = 6_500)
        assertTrue(list.single { BEST_FOR_DEVICE in it.badges }.downloadable)
        assertTrue(list.all { it.downloadable })
    }

    @Test fun speedFollowsStepsAndNetworkSize() {
        fun speed(id: String) = ImageModelRecommender.recommend(16_000).single { it.manifest.id == id }.speed
        assertEquals(ImageModelSpeed.FASTEST, speed(ImageModelCatalog.SDXS_ID))
        assertEquals(ImageModelSpeed.FAST, speed(ImageModelCatalog.LCM_ID))
        assertEquals(ImageModelSpeed.FAST, speed(ImageModelCatalog.DREAMSHAPER_LCM_ID))
        assertEquals(ImageModelSpeed.MODERATE, speed(ImageModelCatalog.TINY_SD_ID))
        assertEquals(ImageModelSpeed.SLOW, speed(ImageModelCatalog.SD15_ID))
    }

    @Test fun theStudioListsTheSmallestDownloadFirstAndKeepsTheBadges() {
        val ranked = ImageModelRecommender.recommend(totalRamMb = 12_000)
        val sizes = ranked.smallestFirst().map { row -> row.manifest.files.sumOf { it.sizeBytes } }
        assertEquals(sizes.sorted(), sizes)
        assertEquals(1, ranked.smallestFirst().count { BEST_FOR_DEVICE in it.badges })
    }
}
