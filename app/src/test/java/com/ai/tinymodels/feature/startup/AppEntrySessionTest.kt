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

    private fun authorized() = AppEntrySession().let { it.unlocked(it.generation) }
    private fun AppEntrySession.isOpen() = canShowContent(lockEnabled = true)

    @Test
    fun `rotation preserves an existing grant but cannot unlock a new entry`() {
        assertTrue(authorized().stopped(changingConfigurations = true, now = 10).resumed(11).isOpen())
        assertFalse(AppEntrySession().stopped(changingConfigurations = true, now = 10).resumed(11).isOpen())
        assertFalse(authorized().stopped(changingConfigurations = false, now = 10).resumed(11).isOpen())
    }

    @Test
    fun `a matching picker result including cancellation keeps the session for one return`() {
        val picker = authorized().pickerLaunched(requestCode = 123, now = 0)
            .stopped(changingConfigurations = false, now = 10)
            .stopped(changingConfigurations = true, now = 20)
        val returned = picker.pickerReturned(123).resumed(30)
        assertTrue(returned.isOpen())
        assertFalse(returned.stopped(changingConfigurations = false, now = 40).isOpen())
    }

    @Test
    fun `a launch with no matching return never excuses a later background`() {
        val picker = authorized().pickerLaunched(123, 0).stopped(false, 10)
        assertFalse(picker.resumed(20).isOpen())
        assertFalse(picker.pickerReturned(999).resumed(20).isOpen())
        assertFalse(picker.pickerReturned(123).resumed(600_000).isOpen())
        assertFalse(authorized().pickerLaunched(-1, 0).stopped(false, 10).isOpen())
    }

    @Test
    fun `a new intent screen off or home revokes a pending grant before any late return`() {
        val picker = authorized().pickerLaunched(123, 0).stopped(false, 10)
        val revoked = picker.backgrounded().pickerReturned(123).resumed(20)
        assertFalse(revoked.isOpen())
        assertFalse(revoked.unlocked(picker.generation).isOpen())
        assertFalse(AppEntrySession().pickerReturned(123).resumed(20).isOpen())
        assertFalse(AppEntrySession().pickerLaunched(123, 0).pickerReturned(123).resumed(20).isOpen())
    }

    @Test
    fun `only a direct interstitial return preserves access`() {
        val ad = authorized().adStarted(0).stopped(false, 10)
        val dismissed = ad.resumed(20)
        assertTrue(dismissed.isOpen())
        assertFalse(dismissed.stopped(false, 30).isOpen())
        assertFalse(ad.adBackgrounded().resumed(20).isOpen())
        assertFalse(ad.resumed(600_000).isOpen())
        assertFalse(ad.backgrounded().resumed(20).isOpen())
        assertFalse(AppEntrySession().adStarted(0).resumed(20).isOpen())
    }
}
