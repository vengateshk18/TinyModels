package com.ai.tinymodels.core.imagegen

import com.ai.tinymodels.R
import com.ai.tinymodels.domain.model.ImageModelFamily

data class ImageModel(
    val manifest: ImageModelManifest,
    val addedAtMillis: Long,
    val isImported: Boolean = false,
) {
    val id: String get() = manifest.id
}

data class ImageModelLicenseDocument(val name: String, val assetPath: String)

data class ImageModelDownloadLicense(
    /** Change whenever the model revision or terms change; WorkManager rechecks it before starting. */
    val id: String,
    val sourcePageUrl: String,
    val documents: List<ImageModelLicenseDocument>,
)

data class ImageModelDownloadChoice(
    val manifest: ImageModelManifest,
    val license: ImageModelDownloadLicense,
    val fitsMemory: Boolean,
    /** Measured end-to-end for 512 square on the Moto G96 CPU, not a promise for this device. Null if never measured. */
    val measuredSeconds: Int?,
    val isSlow: Boolean,
)

/**
 * How a model compares with the others, used only for recommendations and labels.
 * [computeScale] is the denoiser's cost per step relative to a full SD 1.5 UNet.
 */
data class ImageModelProfile(
    val quality: Int,
    val computeScale: Float,
    val summaryRes: Int,
)

object ImageModelCatalog {
    const val SDXS_ID = "sdxs-512-dreamshaper-q8"
    const val LCM_ID = "sd15-lcm-merged-q8"
    const val TINY_SD_ID = "tiny-sd-q8"
    const val DREAMSHAPER_LCM_ID = "dreamshaper8-lcm-q8"
    const val SD15_ID = "sd15-q8"
    private const val lcmPublisher = "https://huggingface.co/mpastusiak/sd-1.5-lcm-merged-gguf"
    private const val lcmRevision = "51eb5bc23f22957f6aa2f4b821972500024f316b"
    // Each source was checked to be a complete single-file SD 1.x GGUF (UNet, CLIP text encoder
    // and VAE) that the vendored stable-diffusion.cpp detects. Sizes and digests come from the
    // pinned revision's LFS metadata; the worker re-verifies both before a model can load.
    private const val tinyPublisher = "https://huggingface.co/turingevo/tiny-sd-gguf"
    private const val tinyRevision = "d976090b0a421c99575e2d4ff0c2b12ab234146e"
    private const val dreamshaperPublisher = "https://huggingface.co/haven-ai-companion/dreamshaper8-lcm-gguf"
    private const val dreamshaperRevision = "56ac67e016b599c1eaf5be04e68980ff6bbdfa32"
    private const val sd15Publisher = "https://huggingface.co/second-state/stable-diffusion-v1-5-GGUF"
    private const val sd15Revision = "031b5f5df991f511b3f5fa8fed6d99048ababb69"
    // IDKiro SDXS-512 DreamShaper, converted to GGUF by concedo. Both repositories are tagged
    // openrail++ on Hugging Face, which is the CreativeML Open RAIL++-M license shipped below.
    private const val sdxsPublisher = "https://huggingface.co/concedo/sdxs-512-tinySDdistilled-GGUF"
    private const val sdxsRevision = "3144d898d61492f8382ffcabec055733fc5b2a0e"
    internal const val RAIL_M_ASSET = "licenses/image-model/creative-ml-open-rail-m.txt"
    internal const val RAIL_PP_M_ASSET = "licenses/image-model/creative-ml-open-rail-pp-m.txt"
    private const val railM = RAIL_M_ASSET
    private const val railPlusPlusM = RAIL_PP_M_ASSET

    val entries: List<ImageModelManifest> = listOf(
        ImageModelManifest(
            id = SDXS_ID,
            displayNameRes = R.string.image_model_sdxs_dreamshaper,
            family = ImageModelFamily.SDXS,
            license = "Open RAIL++-M",
            files = listOf(
                ImageModelFile(
                    name = "sdxs-512-tinySDdistilled_Q8_0.gguf",
                    sizeBytes = 682_847_200L,
                    sha256 = "409ab23582ee074c6b9d5395784fc0741b0599fb9d138686c69087c71678eb6a",
                    role = ImageFileRole.CHECKPOINT,
                    downloadUrl = "$sdxsPublisher/resolve/$sdxsRevision/sdxs-512-tinySDdistilled_Q8_0.gguf",
                ),
            ),
            defaultWidth = 512,
            defaultHeight = 512,
            minSteps = 1,
            maxSteps = 1,
            defaultSteps = 1,
            defaultGuidance = 1f,
            requiresGuidanceOne = true,
            minRamMb = 6144,
        ),
        ImageModelManifest(
            id = LCM_ID,
            displayNameRes = R.string.image_model_lcm_merged,
            family = ImageModelFamily.SD15_LCM,
            license = "CreativeML Open RAIL-M + CreativeML Open RAIL++-M",
            files = listOf(
                ImageModelFile(
                    name = "sd-1.5-lcm-merged-q8_0.gguf",
                    sizeBytes = 1_801_604_880L,
                    sha256 = "84dcd46827cf0d82efe6a440e635603c2482da47adcca8ebf563e33f0c7d524f",
                    role = ImageFileRole.CHECKPOINT,
                    downloadUrl = "$lcmPublisher/resolve/$lcmRevision/sd-1.5-lcm-merged-q8_0.gguf",
                ),
            ),
            defaultWidth = 512,
            defaultHeight = 512,
            minSteps = 4,
            maxSteps = 4,
            defaultSteps = 4,
            defaultGuidance = 1f,
            requiresGuidanceOne = true,
            minRamMb = 7168,
            defaultSampler = "lcm",
        ),
        // Segmind Tiny SD (distilled SD 1.5 UNet without a middle block), CreativeML Open RAIL-M upstream.
        ImageModelManifest(
            id = TINY_SD_ID,
            displayNameRes = R.string.image_model_tiny_sd,
            family = ImageModelFamily.SD15_TINY,
            license = "CreativeML Open RAIL-M",
            files = listOf(
                ImageModelFile(
                    name = "segmind_tiny-sd-q8_0.gguf",
                    sizeBytes = 853_972_416L,
                    sha256 = "f23cd08965d55fc0887da4146a4f0785850037420f73b7347b62eeb4be13a300",
                    role = ImageFileRole.CHECKPOINT,
                    downloadUrl = "$tinyPublisher/resolve/$tinyRevision/segmind_tiny-sd-q8_0.gguf",
                ),
            ),
            defaultWidth = 512,
            defaultHeight = 512,
            minSteps = 12,
            maxSteps = 30,
            defaultSteps = 20,
            defaultGuidance = 7f,
            requiresGuidanceOne = false,
            // A "6 GB" phone reports about 5.5 GiB. Generation still rechecks free memory first.
            minRamMb = 5120,
        ),
        // Lykon DreamShaper 8 LCM, CreativeML Open RAIL-M.
        ImageModelManifest(
            id = DREAMSHAPER_LCM_ID,
            displayNameRes = R.string.image_model_dreamshaper_lcm,
            family = ImageModelFamily.SD15_LCM,
            license = "CreativeML Open RAIL-M",
            files = listOf(
                ImageModelFile(
                    name = "DreamShaper8_LCM_q8_0.gguf",
                    sizeBytes = 1_802_206_336L,
                    sha256 = "dd06826d1eca711efa38190395a5ee949d0427fc6422c39433358a815e5b066c",
                    role = ImageFileRole.CHECKPOINT,
                    downloadUrl = "$dreamshaperPublisher/resolve/$dreamshaperRevision/DreamShaper8_LCM_q8_0.gguf",
                ),
            ),
            defaultWidth = 512,
            defaultHeight = 512,
            minSteps = 4,
            maxSteps = 8,
            defaultSteps = 6,
            defaultGuidance = 1f,
            requiresGuidanceOne = true,
            minRamMb = 7168,
            defaultSampler = "lcm",
        ),
        // Stable Diffusion 1.5 (pruned EMA), CreativeML Open RAIL-M.
        ImageModelManifest(
            id = SD15_ID,
            displayNameRes = R.string.image_model_sd15,
            family = ImageModelFamily.SD15,
            license = "CreativeML Open RAIL-M",
            files = listOf(
                ImageModelFile(
                    name = "stable-diffusion-v1-5-pruned-emaonly-Q8_0.gguf",
                    sizeBytes = 1_763_578_176L,
                    sha256 = "d0555243938c62faeefb4ac93f6c7a053ad373a4290c5256bce229aeb193bf94",
                    role = ImageFileRole.CHECKPOINT,
                    downloadUrl = "$sd15Publisher/resolve/$sd15Revision/stable-diffusion-v1-5-pruned-emaonly-Q8_0.gguf",
                ),
            ),
            defaultWidth = 512,
            defaultHeight = 512,
            minSteps = 12,
            maxSteps = 30,
            defaultSteps = 20,
            defaultGuidance = 7.5f,
            requiresGuidanceOne = false,
            minRamMb = 7168,
        ),
    ).also { list -> list.forEach { it.validate().getOrThrow() } }

    private val licenses = mapOf(
        SDXS_ID to ImageModelDownloadLicense(
            id = "sdxs-$sdxsRevision-rail-pp-m-2023-07-26",
            sourcePageUrl = "$sdxsPublisher/tree/$sdxsRevision",
            documents = listOf(ImageModelLicenseDocument("CreativeML Open RAIL++-M", railPlusPlusM)),
        ),
        LCM_ID to ImageModelDownloadLicense(
            id = "lcm-$lcmRevision-rail-2022-08-22-and-2023-07-26",
            sourcePageUrl = "$lcmPublisher/tree/$lcmRevision",
            documents = listOf(
                ImageModelLicenseDocument("CreativeML Open RAIL-M", "licenses/image-model/creative-ml-open-rail-m.txt"),
                ImageModelLicenseDocument("CreativeML Open RAIL++-M", railPlusPlusM),
            ),
        ),
        TINY_SD_ID to ImageModelDownloadLicense(
            id = "tinysd-$tinyRevision-rail-m-2022-08-22",
            sourcePageUrl = "$tinyPublisher/tree/$tinyRevision",
            documents = listOf(ImageModelLicenseDocument("CreativeML Open RAIL-M", railM)),
        ),
        DREAMSHAPER_LCM_ID to ImageModelDownloadLicense(
            id = "dreamshaper8lcm-$dreamshaperRevision-rail-m-2022-08-22",
            sourcePageUrl = "$dreamshaperPublisher/tree/$dreamshaperRevision",
            documents = listOf(ImageModelLicenseDocument("CreativeML Open RAIL-M", railM)),
        ),
        SD15_ID to ImageModelDownloadLicense(
            id = "sd15-$sd15Revision-rail-m-2022-08-22",
            sourcePageUrl = "$sd15Publisher/tree/$sd15Revision",
            documents = listOf(ImageModelLicenseDocument("CreativeML Open RAIL-M", railM)),
        ),
    )

    private val profiles = mapOf(
        SDXS_ID to ImageModelProfile(quality = 1, computeScale = .35f, summaryRes = R.string.image_model_summary_sdxs),
        TINY_SD_ID to ImageModelProfile(quality = 2, computeScale = .55f, summaryRes = R.string.image_model_summary_tiny),
        LCM_ID to ImageModelProfile(quality = 3, computeScale = 1f, summaryRes = R.string.image_model_summary_lcm),
        DREAMSHAPER_LCM_ID to ImageModelProfile(quality = 4, computeScale = 1f, summaryRes = R.string.image_model_summary_dreamshaper),
        SD15_ID to ImageModelProfile(quality = 4, computeScale = 1f, summaryRes = R.string.image_model_summary_sd15),
    )

    fun profile(id: String): ImageModelProfile? = profiles[id]

    /** Only the SD 1.5 LCM checkpoint has an end-to-end measurement. */
    private val measured = mapOf(LCM_ID to 174)

    fun find(id: String): ImageModelManifest? = entries.firstOrNull { it.id == id }

    fun downloadChoices(totalRamMiB: Int): List<ImageModelDownloadChoice> =
        licenses.mapNotNull { (id, license) ->
            val model = downloadable(id) ?: return@mapNotNull null
            ImageModelDownloadChoice(
                manifest = model,
                license = license,
                fitsMemory = totalRamMiB >= model.minRamMb,
                measuredSeconds = measured[id],
                // Every model takes minutes on a phone CPU; Fast here only means faster than the others.
                isSlow = true,
            )
        }

    // Downloads are only resolved from this compiled manifest; callers never supply URLs.
    internal fun downloadable(id: String): ImageModelManifest? =
        find(id)?.takeIf { model -> licenses.containsKey(id) && model.files.all { it.downloadUrl != null } }

    internal fun authorizedDownload(id: String, acceptedLicenseId: String?): ImageModelManifest? =
        downloadable(id)?.takeIf { acceptedLicenseId != null && licenses[id]?.id == acceptedLicenseId }

    internal fun withImportName(displayName: String): ImageModelManifest? =
        entries.singleOrNull { it.files.singleOrNull()?.name.equals(displayName, ignoreCase = true) }

    /** Size may identify a pinned candidate only after the caller observes GGUF magic. */
    internal fun forGgufImportSize(size: Long?): ImageModelManifest? = size?.let {
        entries.singleOrNull { model ->
            model.files.singleOrNull()?.let { file ->
                file.name.endsWith(".gguf", ignoreCase = true) && file.sizeBytes == size
            } == true
        }
    }

    internal fun forImport(displayName: String, size: Long?): ImageModelManifest? {
        // Never reinterpret a damaged known file as another checkpoint with the same byte count.
        withImportName(displayName)?.let { named ->
            return named.takeIf { size == null || it.files.single().sizeBytes == size }
        }
        if (size == null) return null
        return entries.singleOrNull { model ->
            val file = model.files.singleOrNull() ?: return@singleOrNull false
            file.name.substringAfterLast('.').equals(displayName.substringAfterLast('.', ""), ignoreCase = true) &&
                file.sizeBytes == size
        }
    }
}
