package com.ai.tinymodels.feature.models.screens

import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.MobileFit
import com.ai.tinymodels.feature.models.ModelCardFacts
import com.ai.tinymodels.feature.models.imageCatalogRepo
import com.ai.tinymodels.feature.models.imageCatalogRevision
import java.util.Locale

/** What the downloaded chat model page shows, read from the repo id and the file name. */
internal data class DownloadedTextFacts(
    val title: String,
    val publisher: String?,
    val repoLabel: String?,
    val quantization: String?,
    val parameters: String?,
    val repoUrl: String?,
)

internal enum class DownloadedFit { FITS, TOO_LARGE, UNKNOWN }

/** What the downloaded image model page shows about where the file came from. */
internal data class DownloadedImageFacts(
    val publisher: String?,
    val repo: String?,
    val shortRevision: String?,
    val quantization: String?,
    val repoUrl: String?,
    val recommendedRam: String,
)

private val hubRepo = Regex("""[A-Za-z0-9][A-Za-z0-9_.-]*/[A-Za-z0-9][A-Za-z0-9_.-]*""")

internal fun downloadedTextFacts(file: DownloadedModelFile): DownloadedTextFacts {
    val fileName = file.fileName.substringAfterLast('/')
    val stem = fileName.substringBeforeLast('.', fileName)
    // Imported files keep a made-up id, so only a downloaded "owner/name" id names a repo.
    val repo = file.modelId.takeIf { !file.isImported && hubRepo.matches(it) }
    val parameters = (MobileFit.paramsBillionsIn(fileName) + repo.orEmpty().let(MobileFit::paramsBillionsIn)).minOrNull()
    return DownloadedTextFacts(
        title = repo?.substringAfter('/') ?: stem,
        publisher = repo?.substringBefore('/'),
        repoLabel = repo?.replace("/", " / "),
        quantization = ModelCardFacts.quantizationOfName(fileName),
        parameters = ModelCardFacts.formatParameters(parameters),
        repoUrl = repo?.let { "https://huggingface.co/$it" },
    )
}

/** Judged against total RAM, like the download screen, so it does not flicker with free memory. */
internal fun downloadedTextFit(sizeBytes: Long, totalRamBytes: Long): DownloadedFit = when {
    sizeBytes <= 0 || totalRamBytes <= 0 -> DownloadedFit.UNKNOWN
    MemoryUtils.canLoadModelOfSize(sizeBytes, totalRamBytes) -> DownloadedFit.FITS
    else -> DownloadedFit.TOO_LARGE
}

internal fun downloadedImageFacts(manifest: ImageModelManifest): DownloadedImageFacts {
    val repo = imageCatalogRepo(manifest)
    return DownloadedImageFacts(
        publisher = repo?.substringBefore('/'),
        repo = repo,
        shortRevision = imageCatalogRevision(manifest)?.take(8),
        quantization = manifest.files.firstNotNullOfOrNull { ModelCardFacts.quantizationOfName(it.name) },
        repoUrl = repo?.let { "https://huggingface.co/$it" },
        recommendedRam = ramGbLabel(manifest.minRamMb),
    )
}

/** "6 GB", "7.1 GB": RAM the way phone specs write it. */
internal fun ramGbLabel(megabytes: Int): String {
    val tenths = Math.round(megabytes / 1024.0 * 10).toInt()
    return if (tenths % 10 == 0) "${tenths / 10} GB" else String.format(Locale.US, "%.1f GB", tenths / 10.0)
}
