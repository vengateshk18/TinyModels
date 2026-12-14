package com.ai.tinymodels.feature.settings

import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT as DEFAULT
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED as DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED as ENABLED
import com.ai.tinymodels.feature.settings.LauncherIcon.CHRISTMAS
import com.ai.tinymodels.feature.settings.LauncherIcon.CLASSIC
import com.ai.tinymodels.feature.settings.LauncherIcon.MIDNIGHT
import com.ai.tinymodels.feature.settings.LauncherIcon.PORCELAIN
import com.ai.tinymodels.feature.settings.LauncherIcon.STARLIGHT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherIconsTest {
    @Test fun packageManagerStateRemembersTheIconAcrossControllerInstances() {
        val components = FakeLauncherComponents()
        assertEquals(CLASSIC, components.controller().current())

        assertTrue(components.controller().select(STARLIGHT))

        assertEquals(STARLIGHT, components.controller().current())
        assertEquals(setOf(STARLIGHT), components.enabledIcons())
    }

    @Test fun christmasCanBeSelectedAndReplacedOnBothAndroidPaths() {
        for (atomic in listOf(false, true)) {
            val components = FakeLauncherComponents(atomic)
            assertTrue(components.controller().select(CHRISTMAS))
            assertEquals(CHRISTMAS, components.controller().current())
            assertEquals(setOf(CHRISTMAS), components.enabledIcons())
            assertTrue(components.controller().select(CLASSIC))
            assertEquals(setOf(CLASSIC), components.enabledIcons())
        }
    }

    @Test fun modernAndroidSwitchesAllChangedComponentsInOneBatch() {
        val components = FakeLauncherComponents(atomic = true)
        val icons = components.controller()

        assertTrue(icons.select(MIDNIGHT))
        assertTrue(icons.select(MIDNIGHT))
        assertTrue(icons.select(CLASSIC))

        assertEquals(
            listOf(
                mapOf(MIDNIGHT to ENABLED, CLASSIC to DISABLED),
                mapOf(CLASSIC to DEFAULT, MIDNIGHT to DEFAULT),
            ),
            components.batches,
        )
        assertEquals(emptyList<Pair<LauncherIcon, Int>>(), components.writes)
        assertEquals(setOf(CLASSIC), components.enabledIcons())
    }

    @Test fun olderAndroidEnablesReplacementBeforeDisablingThePreviousIcon() {
        val components = FakeLauncherComponents()
        val icons = components.controller()
        assertTrue(icons.select(MIDNIGHT))
        components.writes.clear()

        assertTrue(icons.select(PORCELAIN))

        assertEquals(listOf(PORCELAIN to ENABLED, MIDNIGHT to DEFAULT), components.writes)
        assertEquals(setOf(PORCELAIN), components.enabledIcons())
    }

    @Test fun olderAndroidRollsBackIfItCannotDisableThePreviousIcon() {
        val components = FakeLauncherComponents().apply { reject = CLASSIC to DISABLED }
        val icons = components.controller()

        assertFalse(icons.select(STARLIGHT))

        assertEquals(listOf(STARLIGHT to ENABLED, STARLIGHT to DEFAULT), components.writes)
        assertEquals(CLASSIC, icons.current())
        assertEquals(setOf(CLASSIC), components.enabledIcons())
    }

    private class FakeLauncherComponents(private val atomic: Boolean = false) {
        private val states = mutableMapOf<LauncherIcon, Int>()
        val writes = mutableListOf<Pair<LauncherIcon, Int>>()
        val batches = mutableListOf<Map<LauncherIcon, Int>>()
        var reject: Pair<LauncherIcon, Int>? = null

        private fun read(icon: LauncherIcon): Int = states[icon] ?: DEFAULT

        private fun write(icon: LauncherIcon, state: Int) {
            check(icon to state != reject) { "Package manager rejected the component change" }
            writes += icon to state
            states[icon] = state
            check(enabledIcons().isNotEmpty()) { "The app has no enabled launcher icon" }
        }

        private fun batch(changes: Map<LauncherIcon, Int>) {
            batches += changes
            states.putAll(changes)
        }

        fun controller() = LauncherIcons(
            readState = ::read,
            writeState = ::write,
            writeStates = if (atomic) ::batch else null,
        )

        fun enabledIcons(): Set<LauncherIcon> = LauncherIcon.entries.filterTo(mutableSetOf()) {
            read(it) == ENABLED || (it == CLASSIC && read(it) == DEFAULT)
        }
    }
}
