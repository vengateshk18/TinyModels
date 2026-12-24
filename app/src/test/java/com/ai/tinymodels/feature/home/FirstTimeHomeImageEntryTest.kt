package com.ai.tinymodels.feature.home

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstTimeHomeImageEntryTest {
    private fun home(file: String) = File("src/main/java/com/ai/tinymodels/feature/home/$file").readText()

    @Test
    fun theDeviceCardStaysOnTopAndTheSwitchSitsRightAboveTheRecommendedModel() {
        val source = home("FirstTimeHome.kt")
        val device = source.indexOf("CapabilityCard(state.device, state.freeStorageBytes")
        val switch = source.indexOf("ModelKindSwitch(")
        val pick = source.indexOf("RecommendedCard(")
        assertTrue("device $device, switch $switch, recommended $pick", device in 0 until switch && switch < pick)
        assertTrue("Images are only offered where Image Studio exists", "if (onCreateImage != null) ModelKindSwitch(" in source)
    }

    @Test
    fun homeNeverLoadsAModel() {
        for (file in File("src/main/java/com/ai/tinymodels/feature/home").walk().filter { it.extension == "kt" }) {
            val code = file.readText()
            assertTrue("${file.name} must not touch the model in memory", "ModelManager" !in code && "loadModel(" !in code)
        }
    }

    @Test
    fun tinyHasItsOwnRowSoItCannotCoverTheTitleOrTheButtons() {
        val hero = home("HomeHero.kt")
        assertTrue("The sentence takes the width Tiny leaves", "Modifier.weight(1f)" in hero.substringAfter("private fun TinyRow("))
        assertTrue("Nothing is pulled up into the top bar", "offset(" !in hero && "zIndex" !in hero)
    }
}
