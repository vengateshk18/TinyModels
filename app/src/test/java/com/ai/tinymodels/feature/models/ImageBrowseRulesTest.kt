package com.ai.tinymodels.feature.models

import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.imagegen.ImageModelRecommender
import com.ai.tinymodels.data.imagegen.hub.HubImageDetails
import com.ai.tinymodels.data.imagegen.hub.HubImageFile
import com.ai.tinymodels.data.imagegen.hub.HubImageRepo
import com.ai.tinymodels.data.imagegen.hub.HubLicenseSource
import com.ai.tinymodels.domain.model.ImageModelFamily
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageBrowseRulesTest {
    private val rows = ImageModelRecommender.recommend(6_144)
    private val first = rows.first()
    private val names = rows.associate { it.manifest.id to it.manifest.id }

    @Test fun searchMatchesNameAndPublisherWithoutChangingTheCatalog() {
        assertEquals(listOf(first), browse(first.manifest.id))
        assertTrue(browse(imageBrowsePublisher(first).uppercase()).contains(first))
        assertTrue(browse("not-a-model").isEmpty())
    }

    @Test fun filtersFitAndVerifiedInstallationIndependently() {
        val options = ImageBrowseOptions(fitOnly = true, installed = ImageInstalledFilter.DOWNLOADED)
        assertEquals(listOf(first), browse(options = options, installed = setOf(first.manifest.id)))
        assertTrue(browse(options = options).isEmpty())
        assertFalse(browse(options = options.copy(installed = ImageInstalledFilter.NOT_DOWNLOADED),
            installed = setOf(first.manifest.id)).contains(first))
    }

    @Test fun smallestAndFastestKeepSeparateFitSectionsAndOneBestModel() {
        val sections = imageBrowseSections(rows, "", names, emptySet(),
            ImageBrowseOptions(sort = ImageBrowseSort.SMALLEST))
        assertEquals(listOf(first), sections.single { it.kind == ImageBrowseGroup.BEST }.rows)
        assertEquals(rows.size, sections.sumOf { it.rows.size })
        assertTrue(sections.single { it.kind == ImageBrowseGroup.NEEDS_MEMORY }.rows.none { it.fits })
        for (section in sections) {
            val sizes = section.rows.map { it.manifest.files.sumOf { file -> file.sizeBytes } }
            assertEquals(sizes.sorted(), sizes)
        }
        val fastSections = imageBrowseSections(rows, "", names, emptySet(),
            ImageBrowseOptions(sort = ImageBrowseSort.FASTEST))
        fastSections.forEach { section ->
            val scores = section.rows.map { imageBrowseCost(it) }
            assertEquals(scores.sorted(), scores)
        }
    }

    @Test fun familyFilterPreservesOnlyMatchingCatalogEntriesOffline() {
        val family = first.manifest.family
        val filtered = browse(options = ImageBrowseOptions(family = family))
        assertEquals(rows.filter { it.manifest.family == family }, filtered)
        assertTrue(ImageBrowseOptions(family = family).hasFilters)
    }

    @Test fun activeDotsAreIndependent() {
        assertFalse(ImageBrowseOptions().hasFilters)
        assertFalse(ImageBrowseOptions().hasSort)
        assertTrue(ImageBrowseOptions(fitOnly = true).hasFilters)
        assertTrue(ImageBrowseOptions(sort = ImageBrowseSort.SMALLEST).hasSort)
    }

    private val sd15 = ImageModelCatalog.find(ImageModelCatalog.SD15_ID)!!

    private fun hubManifest(seed: Char, size: Long, ram: Int, family: ImageModelFamily = ImageModelFamily.SD15) =
        sd15.copy(
            id = "hub:" + seed.toString().repeat(64), family = family, minRamMb = ram,
            files = listOf(sd15.files.single().copy(name = "m-$seed.gguf", sizeBytes = size, sha256 = seed.toString().repeat(64))),
        )

    private fun hub(id: String, downloads: Long, updated: String, vararg manifests: ImageModelManifest) = HubImageDetails(
        HubImageRepo(id, downloads, updated, emptyList(), likes = downloads / 10),
        manifests.map { HubImageFile(id, "a".repeat(40), it.files.single().name, it, "creativeml-openrail-m",
            HubLicenseSource.Bundled(ImageModelCatalog.RAIL_M_ASSET)) },
    )

    private fun tested(route: String, downloads: Long?, updated: String?, size: Long) = ImageListRow(
        route = route, title = route, publisher = "p", tested = true,
        files = listOf(sd15.copy(id = route.substringAfterLast('/'),
            files = listOf(sd15.files.single().copy(sizeBytes = size, sha256 = "f".repeat(64))))),
        downloads = downloads, likes = null, lastModified = updated,
    )

    @Test fun catalogRepoAndRevisionComeFromThePinnedDownloadUrl() {
        val sdxs = ImageModelCatalog.find(ImageModelCatalog.SDXS_ID)!!
        assertEquals("concedo/sdxs-512-tinySDdistilled-GGUF", imageCatalogRepo(sdxs))
        assertEquals("3144d898d61492f8382ffcabec055733fc5b2a0e", imageCatalogRevision(sdxs))
    }

    @Test fun communityRowsDropCatalogCopiesAndHonourFitFamilyAndInstallFilters() {
        val small = hubManifest('a', 1_600_000_000, 7_168)
        val big = hubManifest('b', 2_100_000_000, 9_216)
        val lcm = hubManifest('c', 1_800_000_000, 7_168, ImageModelFamily.SD15_LCM)
        val copy = sd15.copy(id = "hub:" + "d".repeat(64))
        val details = listOf(hub("owner/one", 5, "2026-01-01", small, big), hub("other/lcm", 9, "2026-02-01", lcm),
            hub("dup/copy", 1, "2026-03-01", copy))
        val rows = imageCommunityRows(details, setOf(sd15.files.single().sha256), emptySet(), 8_192, ImageBrowseOptions())
        assertEquals(listOf("repo:owner/one", "repo:other/lcm"), rows.map { it.route })
        assertEquals("one", rows.first().title)
        assertEquals(2, rows.first().fileCount)
        assertEquals("owner", rows.first().publisher)
        assertFalse(rows.first().tested)
        val fitting = imageCommunityRows(details, emptySet(), emptySet(), 8_192, ImageBrowseOptions(fitOnly = true))
        assertEquals(listOf(small.id), fitting.first().files.map { it.id })
        val lcmOnly = imageCommunityRows(details, emptySet(), emptySet(), 8_192,
            ImageBrowseOptions(family = ImageModelFamily.SD15_LCM))
        assertEquals(listOf("repo:other/lcm"), lcmOnly.map { it.route })
        val downloaded = imageCommunityRows(details, emptySet(), setOf(lcm.id), 8_192,
            ImageBrowseOptions(installed = ImageInstalledFilter.DOWNLOADED))
        assertEquals(listOf("repo:other/lcm"), downloaded.map { it.route })
    }

    @Test fun oneListMergesATestedRepoWithItsOtherHubFiles() {
        val tested = tested("repo:same/repo", 10, "2026-05-01", 1_700_000_000)
        val extra = hubManifest('e', 1_500_000_000, 7_168)
        val community = imageCommunityRows(listOf(
            hub("same/repo", 10, "2026-05-01", extra),
            hub("other/repo", 3, "2026-02-01", hubManifest('o', 1_600_000_000, 7_168)),
        ), emptySet(), emptySet(), 8_192, ImageBrowseOptions())
        val list = imageBrowseList(listOf(tested), community, ImageBrowseOptions())
        assertEquals(listOf("repo:same/repo", "repo:other/repo"), list.map { it.route })
        val merged = list.first()
        assertEquals(2, merged.fileCount)
        assertEquals(1_500_000_000L..1_700_000_000L, merged.sizeRange)
        assertEquals(listOf("repo", extra.id), merged.files.map { it.id })
    }

    @Test fun sortsApplyToTheWholeListAndRecommendedKeepsTestedFirst() {
        val testedRows = listOf(tested("x", 10, "2026-05-01", 900), tested("y", 90, "2026-01-01", 500))
        val community = imageCommunityRows(listOf(
            hub("a/slow", 5, "2026-09-01", hubManifest('a', 2_000_000_000, 7_168)),
            hub("b/popular", 500, "2026-03-01", hubManifest('b', 1_500_000, 7_168)),
        ), emptySet(), emptySet(), 8_192, ImageBrowseOptions())
        fun order(sort: ImageBrowseSort) = imageBrowseList(testedRows, community, ImageBrowseOptions(sort = sort)).map { it.route }
        assertEquals(listOf("x", "y", "repo:a/slow", "repo:b/popular"), order(ImageBrowseSort.RECOMMENDED))
        assertEquals(listOf("repo:b/popular", "y", "x", "repo:a/slow"), order(ImageBrowseSort.DOWNLOADS))
        assertEquals(listOf("repo:a/slow", "x", "repo:b/popular", "y"), order(ImageBrowseSort.RECENT))
        assertEquals(listOf("y", "x", "repo:b/popular", "repo:a/slow"), order(ImageBrowseSort.SMALLEST))
    }

    @Test fun communityRowsCountFilesTheListDidNotProbe() {
        val probed = hub("owner/three", 5, "2026-01-01", hubManifest('a', 1_600_000_000, 7_168))
            .copy(weightSizes = listOf(1_600_000_000L, 1_700_000_000L, 2_000_000_000L))
        val row = imageCommunityRows(listOf(probed), emptySet(), emptySet(), 8_192, ImageBrowseOptions()).single()
        assertEquals(3, row.fileCount)
        assertEquals(1_600_000_000L..2_000_000_000L, row.sizeRange)
    }

    @Test fun recommendedFileIsTheSmallestOneThatFitsThisPhone() {
        val small = hubManifest('a', 1_600_000_000, 7_168)
        val big = hubManifest('b', 2_100_000_000, 7_680)
        assertEquals(small.id, recommendedImageFile(listOf(big, small), 8_192))
        assertNull(recommendedImageFile(listOf(big, small), 4_096))
    }

    @Test fun samplerAndGuidanceReadLikeTheStudioControls() {
        assertEquals("Euler A", imageSamplerLabel("euler_a"))
        assertEquals("LCM", imageSamplerLabel("lcm"))
        assertEquals("dpm++2m", imageSamplerLabel("dpm++2m"))
        assertEquals("1", imageGuidanceLabel(1f))
        assertEquals("7.5", imageGuidanceLabel(7.5f))
    }

    @Test fun labelsForFamiliesAndLicensesAreReadable() {
        assertEquals("SD 1.5", imageFamilyLabel(ImageModelFamily.SD15))
        assertEquals("SD 1.5 LCM", imageFamilyLabel(ImageModelFamily.SD15_LCM))
        assertEquals("SDXS", imageFamilyLabel(ImageModelFamily.SDXS))
        assertEquals("Tiny SD", imageFamilyLabel(ImageModelFamily.SD15_TINY))
        assertEquals("CreativeML OpenRAIL-M", imageLicenseLabel("creativeml-openrail-m"))
        assertEquals("OpenRAIL++-M", imageLicenseLabel("openrail++"))
        assertEquals("Apache 2.0", imageLicenseLabel("apache-2.0"))
        assertEquals("MIT", imageLicenseLabel("mit"))
        assertEquals("CC BY 4.0", imageLicenseLabel("cc-by-4.0"))
        assertEquals("custom-terms", imageLicenseLabel("custom-terms"))
    }

    private fun browse(query: String = "", options: ImageBrowseOptions = ImageBrowseOptions(),
                       installed: Set<String> = emptySet()) =
        imageBrowseSections(rows, query, names, installed, options).flatMap { it.rows }
}
