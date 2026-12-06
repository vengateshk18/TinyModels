package com.ai.tinymodels.feature.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class HomeAdvisoryPolicyTest {

    @Test
    fun `advisory cards have a localized title and action for every state`() {
        val required = setOf(
            "home_advisory_device_warm",
            "home_advisory_device_hot",
            "home_advisory_battery",
            "home_advisory_warm_tip",
            "home_advisory_hot_tip",
            "home_advisory_battery_tip"
        )
        val locales = listOf("", "-de", "-es", "-fr", "-hi", "-ja", "-ru", "-ta")
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        for (locale in locales) {
            val resources = File("src/main/res/values$locale/strings_home.xml")
            val strings = parser.parse(resources).getElementsByTagName("string")
            val available = (0 until strings.length).mapNotNull { index ->
                val string = strings.item(index)
                string.attributes.getNamedItem("name").nodeValue.takeIf { string.textContent.isNotBlank() }
            }.toSet()
            val missing = required - available
            assertTrue("values$locale is missing advisory copy: $missing", missing.isEmpty())
        }
    }

    @Test
    fun `normal thermal with healthy battery has no advisory`() {
        assertNull(HomeAdvisoryPolicy.resolve(thermalState = 0, batteryLevel = 80, charging = false))
    }

    @Test
    fun `light thermal shows the warm advisory`() {
        assertEquals(HomeAdvisory.THERMAL_WARM, HomeAdvisoryPolicy.resolve(1, 80, false))
        assertEquals(HomeAdvisory.THERMAL_WARM, HomeAdvisoryPolicy.resolve(2, 80, false))
    }

    @Test
    fun `severe thermal shows the hot advisory`() {
        assertEquals(HomeAdvisory.THERMAL_HOT, HomeAdvisoryPolicy.resolve(3, 80, false))
        assertEquals(HomeAdvisory.THERMAL_HOT, HomeAdvisoryPolicy.resolve(6, 80, false))
    }

    @Test
    fun `low battery while discharging shows the battery advisory`() {
        assertEquals(HomeAdvisory.BATTERY_LOW, HomeAdvisoryPolicy.resolve(0, 20, false))
        assertEquals(HomeAdvisory.BATTERY_LOW, HomeAdvisoryPolicy.resolve(0, 5, false))
    }

    @Test
    fun `low battery while charging has no advisory`() {
        assertNull(HomeAdvisoryPolicy.resolve(0, 5, true))
    }

    @Test
    fun `unknown battery level has no advisory`() {
        assertNull(HomeAdvisoryPolicy.resolve(0, -1, false))
    }

    @Test
    fun `thermal takes precedence over low battery`() {
        assertEquals(HomeAdvisory.THERMAL_WARM, HomeAdvisoryPolicy.resolve(1, 5, false))
    }
}
