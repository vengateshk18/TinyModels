package com.ai.tinymodels.feature.models

import com.ai.tinymodels.domain.model.ImageModelFamily
import com.ai.tinymodels.core.imagegen.ImageModelBadge
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.imagegen.ImageModelRecommendation
import com.ai.tinymodels.data.imagegen.hub.HubImageDetails

internal enum class ImageInstalledFilter { ALL, DOWNLOADED, NOT_DOWNLOADED }
internal enum class ImageBrowseSort { RECOMMENDED, SMALLEST, FASTEST, DOWNLOADS, RECENT }
internal enum class ImageBrowseGroup { BEST, MORE, NEEDS_MEMORY }

internal data class ImageBrowseOptions(
    val fitOnly: Boolean = false,
    val installed: ImageInstalledFilter = ImageInstalledFilter.ALL,
    val sort: ImageBrowseSort = ImageBrowseSort.RECOMMENDED,
    val family: ImageModelFamily? = null,
) {
    val hasFilters: Boolean get() = family != null || fitOnly || installed != ImageInstalledFilter.ALL
    val hasSort: Boolean get() = sort != ImageBrowseSort.RECOMMENDED
}

internal data class ImageBrowseSection(
    val kind: ImageBrowseGroup,
    val rows: List<ImageModelRecommendation>,
)

internal fun imageBrowsePublisher(row: ImageModelRecommendation): String =
    row.manifest.files.firstOrNull()?.downloadUrl.orEmpty()
        .substringAfter("://").substringBefore("/resolve/").split('/').getOrNull(1).orEmpty()


internal fun imageBrowseCost(row: ImageModelRecommendation): Float =
    row.manifest.defaultSteps * (ImageModelCatalog.profile(row.manifest.id)?.computeScale ?: 1f)

internal fun imageBrowseSections(
    ranked: List<ImageModelRecommendation>,
    query: String,
    names: Map<String, String>,
    installed: Set<String>,
    options: ImageBrowseOptions,
): List<ImageBrowseSection> {
    val term = query.trim()
    val visible = ranked.filter { row ->
        val id = row.manifest.id
        (!options.fitOnly || row.fits) && (options.family == null || options.family == row.manifest.family) &&
            when (options.installed) {
                ImageInstalledFilter.ALL -> true
                ImageInstalledFilter.DOWNLOADED -> id in installed
                ImageInstalledFilter.NOT_DOWNLOADED -> id !in installed
            } && (term.isEmpty() || names[id].orEmpty().contains(term, ignoreCase = true) ||
                imageBrowsePublisher(row).contains(term, ignoreCase = true))
    }
    return visible.groupBy { row ->
        when {
            !row.fits -> ImageBrowseGroup.NEEDS_MEMORY
            ImageModelBadge.BEST_FOR_DEVICE in row.badges -> ImageBrowseGroup.BEST
            else -> ImageBrowseGroup.MORE
        }
    }.let { groups ->
        ImageBrowseGroup.entries.mapNotNull { group ->
            groups[group]?.let { rows ->
                ImageBrowseSection(group, when (options.sort) {
                    ImageBrowseSort.RECOMMENDED, ImageBrowseSort.DOWNLOADS, ImageBrowseSort.RECENT -> rows
                    ImageBrowseSort.SMALLEST -> rows.sortedBy { row -> row.manifest.files.sumOf { it.sizeBytes } }
                    ImageBrowseSort.FASTEST -> rows.sortedBy(::imageBrowseCost)
                })
            }
        }
    }
}


internal data class ImageListRow(
    val route: String,
    val title: String,
    val publisher: String,
    val tested: Boolean,
    val files: List<ImageModelManifest>,
    val downloads: Long? = null,
    val likes: Long? = null,
    val lastModified: String? = null,
    /** How many files the repo offers; the list may have checked only some of them. */
    val fileCount: Int = files.size,
    val sizeRange: LongRange = files.minOf { m -> m.files.sumOf { it.sizeBytes } }..files.maxOf { m -> m.files.sumOf { it.sizeBytes } },
)


private val pinnedHubUrl = Regex("""https://huggingface\.co/([^/]+/[^/]+)/resolve/([a-fA-F0-9]{40})/.+""")

/** "owner/name" of the Hugging Face repo a tested model is pinned to. */
internal fun imageCatalogRepo(manifest: ImageModelManifest): String? =
    manifest.files.firstNotNullOfOrNull { file -> file.downloadUrl?.let { pinnedHubUrl.matchEntire(it)?.groupValues?.get(1) } }

/** The exact revision a tested model's files are pinned to. */
internal fun imageCatalogRevision(manifest: ImageModelManifest): String? =
    manifest.files.firstNotNullOfOrNull { file -> file.downloadUrl?.let { pinnedHubUrl.matchEntire(it)?.groupValues?.get(2) } }

internal fun imageHubRoute(repoId: String) = "repo:$repoId"

/** Hub results as list rows, without copies of tested files and with the user's filters applied. */
internal fun imageCommunityRows(
    details: List<HubImageDetails>,
    catalogDigests: Set<String>,
    installed: Set<String>,
    ramMb: Int,
    options: ImageBrowseOptions,
): List<ImageListRow> = details.mapNotNull { entry ->
    val files = entry.files.map { it.manifest }.filter { manifest ->
        manifest.files.none { it.sha256.lowercase() in catalogDigests } &&
            (!options.fitOnly || ramMb >= manifest.minRamMb) &&
            (options.family == null || options.family == manifest.family) &&
            when (options.installed) {
                ImageInstalledFilter.ALL -> true
                ImageInstalledFilter.DOWNLOADED -> manifest.id in installed
                ImageInstalledFilter.NOT_DOWNLOADED -> manifest.id !in installed
            }
    }
    // Unfiltered rows describe every file the repo offers, even those the list did not probe.
    val unfiltered = files.size == entry.files.size && entry.weightSizes.size >= files.size
    val sizes = if (unfiltered) entry.weightSizes else files.map { manifest -> manifest.files.sumOf { it.sizeBytes } }
    if (files.isEmpty()) null else ImageListRow(
        fileCount = sizes.size,
        sizeRange = sizes.min()..sizes.max(),
        route = imageHubRoute(entry.repo.id),
        title = entry.repo.name,
        publisher = entry.repo.publisher,
        tested = false,
        files = files,
        downloads = entry.repo.downloads,
        likes = entry.repo.likes,
        lastModified = entry.repo.lastModified,
    )
}

/**
 * One list of Hugging Face models. A repo TinyModels already checked shows its pinned files and
 * any other compatible files found in the same repo as one row. Recommended keeps checked repos
 * first in the recommender's order; every other sort applies to the whole list.
 */
internal fun imageBrowseList(
    tested: List<ImageListRow>,
    community: List<ImageListRow>,
    options: ImageBrowseOptions,
): List<ImageListRow> {
    val extra = community.associateBy { it.route }
    val merged = tested.map { row ->
        val more = extra[row.route] ?: return@map row
        row.copy(
            files = (row.files + more.files).distinctBy { it.id },
            fileCount = row.fileCount + more.fileCount,
            sizeRange = minOf(row.sizeRange.first, more.sizeRange.first)..maxOf(row.sizeRange.last, more.sizeRange.last),
            downloads = row.downloads ?: more.downloads,
            likes = row.likes ?: more.likes,
            lastModified = row.lastModified ?: more.lastModified,
        )
    }
    val testedRoutes = tested.mapTo(hashSetOf()) { it.route }
    val rows = merged + community.filterNot { it.route in testedRoutes }
    return when (options.sort) {
        ImageBrowseSort.RECOMMENDED, ImageBrowseSort.FASTEST -> rows
        ImageBrowseSort.DOWNLOADS -> rows.sortedByDescending { it.downloads ?: -1L }
        ImageBrowseSort.RECENT -> rows.sortedByDescending { it.lastModified.orEmpty() }
        ImageBrowseSort.SMALLEST -> rows.sortedBy { it.sizeRange.first }
    }
}

/** The smallest file this phone has the memory for, or null when none fits. */
internal fun recommendedImageFile(files: List<ImageModelManifest>, ramMb: Int): String? =
    files.filter { ramMb >= it.minRamMb }.minByOrNull { manifest -> manifest.files.sumOf { it.sizeBytes } }?.id

/** Model family names are product names, so they are not translated. */
internal fun imageFamilyLabel(family: ImageModelFamily): String = when (family) {
    ImageModelFamily.SD15_TINY -> "Tiny SD"
    ImageModelFamily.SD15 -> "SD 1.5"
    ImageModelFamily.SD15_LCM -> "SD 1.5 LCM"
    ImageModelFamily.SDXS -> "SDXS"
    ImageModelFamily.SSD1B -> "SSD-1B"
    ImageModelFamily.SDXL -> "SDXL"
}

/** License names as their authors write them; unknown tags are shown unchanged. */
internal fun imageLicenseLabel(tag: String): String = when (tag.lowercase()) {
    "creativeml-openrail-m" -> "CreativeML OpenRAIL-M"
    "openrail++" -> "OpenRAIL++-M"
    "openrail" -> "OpenRAIL"
    "apache-2.0" -> "Apache 2.0"
    "mit" -> "MIT"
    "cc-by-4.0" -> "CC BY 4.0"
    else -> tag
}

/** Sampler names as Image Studio shows them; they are technical names, not translated. */
internal fun imageSamplerLabel(sampler: String): String = when (sampler.lowercase()) {
    "euler_a" -> "Euler A"
    "euler" -> "Euler"
    "lcm" -> "LCM"
    else -> sampler
}

/** Guidance without a trailing ".0", so CFG 1 reads like the value users type. */
internal fun imageGuidanceLabel(guidance: Float): String =
    if (guidance == guidance.toInt().toFloat()) guidance.toInt().toString() else guidance.toString()
