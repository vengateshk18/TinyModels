package com.ai.tinymodels.feature.imagegen

import android.content.Context
import android.os.Build
import android.os.PowerManager
import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.imagegen.StableDiffusionBridge

/** Called off-main; reading storage can hit disk and probing loads the local JNI library. */
internal fun Context.imageDeviceSnapshot(): ImageDeviceSnapshot {
    val memory = MemoryUtils.snapshot(this)
    val mib = 1024L * 1024
    return ImageDeviceSnapshot(
        totalRamMb = (memory.totalBytes / mib).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
        availableRamMb = (memory.availableBytes / mib).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
        freeStorageBytes = minOf(filesDir.usableSpace, cacheDir.usableSpace),
        nativeAvailable = "arm64-v8a" in Build.SUPPORTED_ABIS && StableDiffusionBridge.isAvailable(),
        lowMemory = memory.lowMemory,
        thermalStatus = getSystemService(PowerManager::class.java).currentThermalStatus,
        memoryReserveBytes = memory.thresholdBytes,
    )
}
