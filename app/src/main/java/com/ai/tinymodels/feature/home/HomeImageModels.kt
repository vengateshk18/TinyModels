package com.ai.tinymodels.feature.home

import androidx.annotation.StringRes
import com.ai.tinymodels.R
import com.ai.tinymodels.core.imagegen.ImageModelBadge
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.imagegen.ImageModelRecommender
import com.ai.tinymodels.core.imagegen.ImageModelSpeed
import com.ai.tinymodels.data.imagegen.ImageModelDownloadPhase
import com.ai.tinymodels.data.imagegen.ImageModelDownloadStatus
import com.ai.tinymodels.domain.usecase.model.DownloadState
import com.ai.tinymodels.domain.usecase.model.DownloadStatus
import com.ai.tinymodels.feature.home.model.RecommendedModel
import com.ai.tinymodels.feature.imagegen.ImageDeviceSnapshot
import com.ai.tinymodels.feature.imagegen.ImageModelFit
import com.ai.tinymodels.feature.imagegen.ImageModelFitPolicy

/** The same three levels for text and image models. */
internal enum class HomeTier(@StringRes val labelRes: Int) {
    LOW(R.string.home_tier_low), MEDIUM(R.string.home_tier_medium), HIGH(R.string.home_tier_high)
}

internal val RecommendedModel.tier: HomeTier
    get() = when (tierRes) {
        R.string.model_tier_small -> HomeTier.LOW
        R.string.model_tier_medium -> HomeTier.MEDIUM
        else -> HomeTier.HIGH
    }

internal data class HomeImageOption(
    val manifest: ImageModelManifest, val tier: HomeTier, val fit: ModelFit, val speed: ImageModelSpeed, val installed: Boolean
) {
    val sizeBytes: Long get() = manifest.files.sumOf { it.sizeBytes }
}

internal data class HomeImageModels(val options: List<HomeImageOption>, val recommended: HomeImageOption?)

/** Every tested image model from light to heavy, and the one that suits this phone best right now. */
internal fun homeImageModels(device: ImageDeviceSnapshot, installed: Set<String>): HomeImageModels {
    val options = ImageModelCatalog.entries.map { model ->
        val speed = ImageModelRecommender.speed(model)
        val quality = ImageModelCatalog.profile(model.id)?.quality ?: 0
        HomeImageOption(
            manifest = model,
            tier = when {
                quality <= 2 -> HomeTier.LOW
                speed == ImageModelSpeed.SLOW -> HomeTier.HIGH
                else -> HomeTier.MEDIUM
            },
            fit = when (ImageModelFitPolicy.evaluate(model, device, installed = model.id in installed)) {
                ImageModelFit.INSUFFICIENT_RAM, ImageModelFit.BACKEND_UNAVAILABLE -> ModelFit.NEEDS_RAM
                ImageModelFit.INSUFFICIENT_STORAGE -> ModelFit.NEEDS_STORAGE
                // Heat and other apps in memory pass; they are checked again before drawing.
                ImageModelFit.READY, ImageModelFit.LOW_HEADROOM, ImageModelFit.TOO_HOT -> ModelFit.FITS
            },
            speed = speed,
            installed = model.id in installed
        )
    }.sortedWith(compareBy({ it.tier }, { it.sizeBytes }))
    val best = ImageModelRecommender.recommend(device.totalRamMb, options.filter { it.fit == ModelFit.FITS }.map { it.manifest })
        .firstOrNull { ImageModelBadge.BEST_FOR_DEVICE in it.badges }
    return HomeImageModels(options, options.firstOrNull { it.manifest.id == best?.manifest?.id })
}

internal fun ImageModelDownloadStatus?.asDownloadState(installed: Boolean): DownloadState {
    if (installed) return DownloadState(DownloadStatus.COMPLETED, 1f)
    if (this == null) return DownloadState()
    val status = when (phase) {
        ImageModelDownloadPhase.IDLE -> DownloadStatus.IDLE
        ImageModelDownloadPhase.QUEUED -> DownloadStatus.WAITING_FOR_NETWORK
        ImageModelDownloadPhase.DOWNLOADING -> DownloadStatus.DOWNLOADING
        // The file is here and only being checked.
        ImageModelDownloadPhase.VERIFYING, ImageModelDownloadPhase.COMPLETE -> DownloadStatus.CHECKING_SIZE
        ImageModelDownloadPhase.PAUSED -> DownloadStatus.PAUSED
        ImageModelDownloadPhase.FAILED -> DownloadStatus.FAILED
    }
    val part = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
    return DownloadState(status, part, downloadedBytes, totalBytes, bytesPerSecond)
}
