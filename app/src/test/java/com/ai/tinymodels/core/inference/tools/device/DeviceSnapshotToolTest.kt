package com.ai.tinymodels.core.inference.tools.device

import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceSnapshotToolTest {
    private val measured = ZonedDateTime.of(2026, 12, 17, 14, 30, 5, 0, ZoneId.of("Asia/Kolkata"))
    private val snapshot = DeviceSnapshot(
        measuredAt = measured,
        ramTotalBytes = 7_600_000_000,
        ramAvailableBytes = 3_190_000_000,
        lowMemory = false,
        storageTotalBytes = 118_200_000_000,
        storageFreeBytes = 41_540_000_000,
        batteryPercent = 76,
        charging = true,
        batteryCelsius = 31.4,
        thermalStatus = 0,
    )

    @Test fun everyNumberComesWithTheTimeItWasMeasured() {
        assertEquals(
            """
            Measured on this phone at 14:30:05 on 2026-12-17 (Asia/Kolkata).
            Memory (RAM): 3.2 GB free of 7.6 GB (58% in use).
            Storage: 41.5 GB free of 118.2 GB (65% in use).
            Battery: 76%, charging, 31.4 °C.
            Heat: normal.
            """.trimIndent(),
            DeviceSnapshotFormat.format(snapshot)
        )
    }

    @Test fun warningsAndMissingReadingsAreSpelledOut() {
        val text = DeviceSnapshotFormat.format(
            snapshot.copy(
                ramAvailableBytes = 420_000_000,
                lowMemory = true,
                batteryPercent = null,
                charging = null,
                batteryCelsius = null,
                thermalStatus = 3,
            )
        )
        assertTrue(text.contains("Memory (RAM): 420 MB free of 7.6 GB (94% in use). Android reports low memory."))
        assertTrue(text.contains("Battery: not available."))
        assertTrue(text.contains("Heat: severe; the phone may slow down to cool off."))
    }

    @Test fun theToolTakesNoArgumentsAndReadsFresh() = runBlocking {
        var reads = 0
        val tool = DeviceSnapshotTool { reads++; snapshot }
        assertEquals("device_snapshot", tool.spec.name)
        assertTrue(tool.spec.parameters.isEmpty())
        assertTrue(tool.run(emptyMap()).startsWith("Measured on this phone at 14:30:05"))
        tool.run(emptyMap())
        assertEquals(2, reads)
    }
}
