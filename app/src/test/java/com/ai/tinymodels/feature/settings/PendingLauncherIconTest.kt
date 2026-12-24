package com.ai.tinymodels.feature.settings

import com.ai.tinymodels.feature.settings.LauncherIcon.CLASSIC
import com.ai.tinymodels.feature.settings.LauncherIcon.MIDNIGHT
import com.ai.tinymodels.feature.settings.LauncherIcon.PORCELAIN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Changing the launcher icon disables the component the running screen belongs to, so Android
 * closes the app on the spot. The change therefore waits until the app is in the background.
 */
class PendingLauncherIconTest {
    private val applied = mutableListOf<LauncherIcon>()
    private var succeed = true
    private val pending = PendingLauncherIcon { icon -> applied += icon; succeed }

    @Test fun requestingAnIconDoesNotTouchTheLauncherYet() {
        pending.request(MIDNIGHT)

        assertEquals(MIDNIGHT, pending.icon)
        assertEquals(emptyList<LauncherIcon>(), applied)
    }

    @Test fun flushingAppliesTheRequestedIconOnceAndClearsIt() {
        pending.request(MIDNIGHT)

        assertTrue(pending.flush())
        assertFalse(pending.flush())

        assertEquals(listOf(MIDNIGHT), applied)
        assertNull(pending.icon)
    }

    @Test fun theLastRequestWins() {
        pending.request(MIDNIGHT)
        pending.request(PORCELAIN)
        pending.request(CLASSIC)

        pending.flush()

        assertEquals(listOf(CLASSIC), applied)
    }

    @Test fun flushWithNothingRequestedChangesNothing() {
        assertFalse(pending.flush())
        assertEquals(emptyList<LauncherIcon>(), applied)
    }

    @Test fun aFailedChangeIsDroppedInsteadOfRetriedOnEveryStop() {
        succeed = false
        pending.request(MIDNIGHT)

        assertFalse(pending.flush())
        assertNull(pending.icon)
        assertFalse(pending.flush())

        assertEquals(listOf(MIDNIGHT), applied)
    }
}
