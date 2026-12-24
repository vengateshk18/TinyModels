package com.ai.tinymodels.core.inference.tools.device

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.os.StatFs
import com.ai.tinymodels.core.common.MemoryUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Clock
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

/** Reads the same numbers the Device screen shows, without any permission. */
@Singleton
class AndroidDeviceSnapshotReader @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun read(clock: Clock = Clock.systemDefaultZone()): DeviceSnapshot {
        val memory = MemoryUtils.snapshot(context)
        val storage = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()
        // A sticky broadcast: registering with a null receiver just returns the last value.
        val battery = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val tenthsCelsius = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return DeviceSnapshot(
            measuredAt = ZonedDateTime.now(clock),
            ramTotalBytes = memory.totalBytes,
            ramAvailableBytes = memory.availableBytes,
            lowMemory = memory.lowMemory,
            storageTotalBytes = storage?.totalBytes ?: 0L,
            storageFreeBytes = storage?.availableBytes ?: 0L,
            batteryPercent = if (level >= 0 && scale > 0) level * 100 / scale else null,
            charging = when (status) {
                BatteryManager.BATTERY_STATUS_CHARGING, BatteryManager.BATTERY_STATUS_FULL -> true
                BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING -> false
                else -> null
            },
            batteryCelsius = if (tenthsCelsius == Int.MIN_VALUE) null else tenthsCelsius / 10.0,
            thermalStatus = power?.currentThermalStatus,
        )
    }
}
