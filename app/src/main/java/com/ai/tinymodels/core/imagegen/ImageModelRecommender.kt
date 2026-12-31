package com.ai.tinymodels.core.imagegen

/** Relative speed between catalog models. Every image still takes a while on a phone CPU. */
enum class ImageModelSpeed { FASTEST, FAST, MODERATE, SLOW }

enum class ImageModelBadge { BEST_FOR_DEVICE, FASTEST, BEST_QUALITY, LIGHTEST }

data class ImageModelRecommendation(
    val manifest: ImageModelManifest,
    /** Total device memory meets the model's minimum. Free memory is rechecked before each render. */
    val fits: Boolean,
    /** The app can download it. Otherwise the user imports the exact file themselves. */
    val downloadable: Boolean,
    val speed: ImageModelSpeed,
    val badges: Set<ImageModelBadge>,
)

/** The order of the lists people download from. The badges still say which one suits this phone best. */
internal fun List<ImageModelRecommendation>.smallestFirst(): List<ImageModelRecommendation> =
    sortedBy { row -> row.manifest.files.sumOf { it.sizeBytes } }

object ImageModelRecommender {
    /**
     * Ranks every catalog model for a device with [totalRamMb] of memory.
     *
     * Models that fit come first, led by the one picked for this phone: the best quality that
     * the app can download and that is not slow. Each other badge goes to a different model, so
     * a card never repeats what the top pick already says. Models that need more memory follow,
     * smallest requirement first, without badges.
     */
    fun recommend(
        totalRamMb: Int,
        models: List<ImageModelManifest> = ImageModelCatalog.entries,
    ): List<ImageModelRecommendation> {
        val rows = models.map { model ->
            Row(
                manifest = model,
                fits = totalRamMb >= model.minRamMb,
                downloadable = ImageModelCatalog.downloadable(model.id) != null,
                quality = ImageModelCatalog.profile(model.id)?.quality ?: 0,
                cost = cost(model),
                bytes = model.files.sumOf { it.sizeBytes },
            )
        }
        val fitting = rows.filter { it.fits }
        val byQuality = compareByDescending<Row> { it.quality }.thenBy { it.cost }.thenBy { it.bytes }
        val candidates = fitting.filter { it.downloadable }.ifEmpty { fitting }
        val best = candidates.filter { speedOf(it.cost) != ImageModelSpeed.SLOW }.ifEmpty { candidates }
            .sortedWith(byQuality).firstOrNull()

        val badges = mutableMapOf<Row, MutableSet<ImageModelBadge>>()
        fun award(badge: ImageModelBadge, row: Row?) {
            if (row != null && row != best && badges[row].isNullOrEmpty()) badges.getOrPut(row) { mutableSetOf() } += badge
        }
        best?.let { badges[it] = mutableSetOf(ImageModelBadge.BEST_FOR_DEVICE) }
        award(ImageModelBadge.FASTEST, fitting.minWithOrNull(compareBy<Row> { it.cost }.thenBy { it.bytes }))
        award(ImageModelBadge.BEST_QUALITY, fitting.sortedWith(byQuality).firstOrNull())
        award(ImageModelBadge.LIGHTEST, fitting.filter { it.downloadable }.minByOrNull { it.bytes })

        val ordered = listOfNotNull(best) +
            fitting.filter { it != best }.sortedWith(byQuality) +
            rows.filter { !it.fits }.sortedBy { it.manifest.minRamMb }
        return ordered.map { row ->
            ImageModelRecommendation(
                manifest = row.manifest,
                fits = row.fits,
                downloadable = row.downloadable,
                speed = speedOf(row.cost),
                badges = badges[row].orEmpty(),
            )
        }
    }

    fun speed(model: ImageModelManifest, steps: Int = model.defaultSteps): ImageModelSpeed = speedOf(cost(model, steps))

    private fun cost(model: ImageModelManifest, steps: Int = model.defaultSteps): Float =
        steps * (ImageModelCatalog.profile(model.id)?.computeScale ?: 1f)

    private fun speedOf(cost: Float): ImageModelSpeed = when {
        cost <= 1.5f -> ImageModelSpeed.FASTEST
        cost <= 8f -> ImageModelSpeed.FAST
        cost <= 12f -> ImageModelSpeed.MODERATE
        else -> ImageModelSpeed.SLOW
    }

    private data class Row(
        val manifest: ImageModelManifest,
        val fits: Boolean,
        val downloadable: Boolean,
        val quality: Int,
        val cost: Float,
        val bytes: Long,
    )
}
