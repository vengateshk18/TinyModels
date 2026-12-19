package com.ai.tinymodels.feature.home

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstTimeHomeImageEntryTest {
    @Test
    fun imageStudioEntryPrecedesLocalModelSetupWhenEnabled() {
        val source = File("src/main/java/com/ai/tinymodels/feature/home/FirstTimeHome.kt").readText()
        val entry = source.indexOf("onCreateImage?.let { ImageStudioEntryCard(onClick = it) }")
        val deviceSetup = source.indexOf("CapabilityCard(state.device, state.freeStorageBytes)")
        val modelSetup = source.indexOf("if (selected == null)")
        assertTrue("Image Studio must be reachable before device and text model setup", entry in 0 until deviceSetup && entry < modelSetup)
    }
}
