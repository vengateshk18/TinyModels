package com.ai.tinymodels.feature.startup

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppEntrySessionTest {
    @Test
    fun `a new session opens only when app lock is off`() {
        val session = AppEntrySession()
        assertTrue(session.canShowContent(lockEnabled = false))
        assertFalse(session.canShowContent(lockEnabled = true))
    }

    @Test
    fun `backgrounding revokes access and rejects stale successful callbacks`() {
        val session = AppEntrySession()
        val authenticated = session.unlocked(session.generation)
        assertTrue(authenticated.canShowContent(lockEnabled = true))

        val stopped = authenticated.backgrounded()
        assertFalse(stopped.canShowContent(lockEnabled = true))
        assertFalse(stopped.unlocked(session.generation).canShowContent(lockEnabled = true))
        assertTrue(stopped.unlocked(stopped.generation).canShowContent(lockEnabled = true))
    }
}
