package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.core.imagegen.IMAGE_GENERATION_WORKSPACE_BYTES
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.imagegen.requiredFreeBytes

internal data class ImageDeviceSnapshot(
    val totalRamMb: Int,
    val availableRamMb: Int,
    val freeStorageBytes: Long,
    val nativeAvailable: Boolean,
    val lowMemory: Boolean,
    val thermalStatus: Int,
    val memoryReserveBytes: Long = 0L,
)

internal enum class ImageModelFit {
    READY, BACKEND_UNAVAILABLE, INSUFFICIENT_RAM, INSUFFICIENT_STORAGE, LOW_HEADROOM, TOO_HOT;

    val allowsTransfer: Boolean get() = this == READY || this == LOW_HEADROOM || this == TOO_HOT
    val canGenerate: Boolean get() = this == READY
}

internal object ImageModelFitPolicy {
    private const val MIB = 1024L * 1024
    private const val SEVERE_THERMAL_STATUS = 3

    fun evaluate(
        manifest: ImageModelManifest,
        device: ImageDeviceSnapshot,
        installed: Boolean = false,
        remainingTransferBytesWithReserve: Long? = null,
    ): ImageModelFit {
        if (!device.nativeAvailable) return ImageModelFit.BACKEND_UNAVAILABLE
        if (device.totalRamMb < manifest.minRamMb) return ImageModelFit.INSUFFICIENT_RAM
        val storageNeeded = if (installed) IMAGE_GENERATION_WORKSPACE_BYTES
            else remainingTransferBytesWithReserve ?: manifest.requiredFreeBytes()
        if (device.freeStorageBytes < storageNeeded) return ImageModelFit.INSUFFICIENT_STORAGE
        if (device.thermalStatus >= SEVERE_THERMAL_STATUS) return ImageModelFit.TOO_HOT
        if (!hasHeadroom(
                device.availableRamMb * MIB, device.memoryReserveBytes, device.lowMemory,
                manifest.files.sumOf { it.sizeBytes }
            )
        ) return ImageModelFit.LOW_HEADROOM
        return ImageModelFit.READY
    }

    fun downloadFit(
        manifest: ImageModelManifest,
        device: ImageDeviceSnapshot,
        installed: Boolean = false,
        remainingTransferBytesWithReserve: Long? = null,
    ): ImageModelFit = evaluate(
        manifest,
        // Total RAM decides whether the model can run; Studio refuses to load it. Downloading is allowed.
        device.copy(totalRamMb = maxOf(device.totalRamMb, manifest.minRamMb)),
        installed,
        remainingTransferBytesWithReserve,
    ).let { fit -> if (fit == ImageModelFit.READY && device.totalRamMb < manifest.minRamMb) ImageModelFit.LOW_HEADROOM else fit }

    /**
     * GPU and CPU share the phone's physical RAM. Until measured per SoC, reserve
     * another full set of weights (at least 1 GiB) on top of the existing CPU budget.
     * This is a conservative admission rule, not a measured peak prediction.
     */
    fun hasGpuHeadroom(available: Long, systemThreshold: Long, low: Boolean, weightBytes: Long): Boolean {
        if (available < 0 || weightBytes < 0) return false
        val extra = maxOf(1024 * MIB, weightBytes)
        return available >= extra && hasHeadroom(available - extra, systemThreshold, low, weightBytes)
    }

    // Rechecked by the service immediately before native load; a fit card is not a guarantee.
    fun hasHeadroom(available: Long, systemThreshold: Long, low: Boolean, weightBytes: Long): Boolean {
        val required = maxOf(1280 * MIB, weightBytes + 640 * MIB)
        return !low && available >= required + maxOf(400 * MIB, systemThreshold)
    }
}
