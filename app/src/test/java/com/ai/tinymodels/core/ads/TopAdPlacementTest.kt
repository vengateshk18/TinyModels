package com.ai.tinymodels.core.ads

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class TopAdPlacementTest {
    private fun screen(path: String) = File("src/main/java/com/ai/tinymodels/feature/$path.kt").readText()

    private fun appearsBefore(source: String, placement: String, content: String) {
        val ad = source.indexOf("AdPlacement.$placement")
        val firstContent = source.indexOf(content)
        assertTrue("$placement must be above $content", ad >= 0 && firstContent > ad)
    }

    @Test fun storageAndDeviceInfoPutAdsBeforePrimaryContent() {
        appearsBefore(screen("storage/StorageScreen"), "Storage", "HeroStorageCard(breakdown")
        appearsBefore(screen("home/DeviceInfoScreen"), "DeviceInfo", "Text(device.deviceName")
    }

    @Test fun benchmarkSetupRunningAndResultsExposeTheirOwnTopAd() {
        val benchmark = screen("benchmark/BenchmarkScreen")
        appearsBefore(benchmark.substringAfter("private fun PickerContent"), "BenchmarkInfo", "HeroCard()")
        val running = benchmark.substringAfter("private fun RunningContent").substringBefore("private fun PhaseTimeline")
        appearsBefore(running, "BenchmarkRunning", "ScoreRing(")
        appearsBefore(benchmark.substringAfter("private fun ResultContent"), "BenchmarkResult", "ScoreRing(")
    }
}
