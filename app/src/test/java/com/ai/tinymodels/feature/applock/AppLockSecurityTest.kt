package com.ai.tinymodels.feature.applock

import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppLockSecurityTest {
    @get:Rule val files = TemporaryFolder()
    private var key: SecretKey? = null
    private var boot = 7
    private var clockAvailable = true
    private var uptime = 500_000L

    private fun engine() = AppLockSecurity(
        files.root,
        key = { create ->
            if (create) key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
            checkNotNull(key)
        },
        deleteKey = { key = null },
        clock = { check(clockAvailable); LockClock(boot, uptime) }
    )

    @Test fun `unavailable or negative boot clock prevents activation until recovered`() {
        val lock = engine()
        clockAvailable = false
        assertFalse(lock.enable("9999", null))
        assertFalse(lock.enabled)
        assertNull(key)
        clockAvailable = true
        boot = -1
        assertFalse(lock.enable("9999", null))
        assertFalse(lock.enabled)
        assertNull(key)
        boot = 7
        assertTrue(lock.enable("9999", null))
        clockAvailable = false
        assertEquals(AppLockResult.Unavailable, lock.verify("9999"))
        assertTrue(lock.enabled)
        clockAvailable = true
        assertEquals(AppLockResult.Success, lock.verify("9999"))
    }

    @Test fun `elapsed lockout stays expired across a subsequent reboot`() {
        val lock = engine()
        assertTrue(lock.enable("1234", null))
        repeat(5) { lock.verify("0000") }
        uptime += 600_000
        assertEquals(0L, lock.status().remainingMillis)
        boot++
        uptime = 10_000
        assertEquals(0L, engine().status().remainingMillis)
        assertEquals(AppLockResult.Success, engine().verify("1234"))
    }

    @Test fun `new lock accepts only four ASCII digits and rejects hints that disclose them`() {
        val lock = engine()
        assertFalse(lock.enabled)
        for (pin in listOf("123", "12345", "12a4", "１２３４", " 123")) assertFalse(lock.enable(pin, null))
        for (hint in listOf("code 0123", "0 - 1 - 2 - 3", "０１２３", "𝟘𝟙𝟚𝟛", "a".repeat(101))) {
            assertFalse(lock.enable("0123", hint))
        }
        assertTrue(lock.enable("0123", "   "))
        assertFalse(lock.enable("9999", null))
        assertEquals(AppLockResult.Success, engine().verify("0123"))
    }

    @Test fun `only explicit reveal after two misses decrypts hint and success clears the gate`() {
        val lock = engine()
        assertTrue(lock.enable("0142", "  my first bicycle  "))
        assertTrue(engine().enabled)
        assertNull(lock.revealHint())
        assertEquals(AppLockResult.Incorrect, lock.verify("0000"))
        assertNull(lock.revealHint())
        assertEquals(AppLockResult.Incorrect, lock.verify("0199"))
        assertEquals(AppLockStatus(2, 0, true), engine().status())
        assertEquals("my first bicycle", engine().revealHint())
        assertEquals(AppLockResult.Success, lock.verify("0142"))
        assertNull(lock.revealHint())
        assertEquals(AppLockStatus(0, 0, false), engine().status())
    }

    @Test fun `fifth wrong PIN locks for ten minutes later cycles for thirty until success`() {
        val lock = engine()
        assertTrue(lock.enable("4321", null))
        for (duration in listOf(600_000L, 1_800_000L, 1_800_000L)) {
            repeat(4) { assertEquals(AppLockResult.Incorrect, engine().verify("0000")) }
            assertEquals(AppLockResult.Locked, engine().disable("0000"))
            assertEquals(duration, engine().status().remainingMillis)
            assertEquals(AppLockResult.Locked, lock.verify("4321"))
            uptime += duration - 1
            assertEquals(AppLockResult.Locked, lock.disable("4321"))
            uptime++
            assertEquals(0L, engine().status().remainingMillis)
        }
        assertEquals(AppLockResult.Success, lock.verify("4321"))
        repeat(5) { lock.verify("9999") }
        assertEquals(600_000L, engine().status().remainingMillis)
    }

    @Test fun `reboot credits only elapsed time on new boot and cannot reset failures`() {
        val lock = engine()
        assertTrue(lock.enable("4321", null))
        repeat(5) { lock.verify("0000") }
        boot++
        uptime = 35_000
        assertEquals(565_000L, engine().status().remainingMillis)
        assertEquals(AppLockResult.Locked, lock.verify("4321"))
        uptime += 565_000
        assertEquals(AppLockResult.Success, lock.verify("4321"))
    }

    @Test fun `disable requires a fresh PIN and deletes key and state only on success`() {
        val lock = engine()
        assertTrue(lock.enable("1000", "school"))
        assertEquals(AppLockResult.Success, lock.verify("1000"))
        assertEquals(AppLockResult.Incorrect, lock.disable("0000"))
        assertTrue(engine().enabled)
        assertEquals(AppLockResult.Success, lock.disable("1000"))
        assertFalse(engine().enabled)
        assertNull(key)
        assertEquals(AppLockResult.Unavailable, engine().verify("1000"))
        assertTrue(engine().enable("2000", null))
        assertEquals(AppLockResult.Incorrect, engine().verify("1000"))
    }

    @Test fun `corrupt or missing state and missing key never permit unlock or replacement`() {
        val lock = engine()
        assertTrue(lock.enable("7325", "unique-lock-test-secret"))
        val record = files.root.walk().single(File::isFile)
        val bytes = record.readBytes()
        assertFalse(bytes.toString(Charsets.ISO_8859_1).contains("unique-lock-test-secret"))
        val savedKey = key
        key = null
        assertEquals(AppLockResult.Unavailable, engine().verify("7325"))
        assertNull(engine().revealHint())
        key = savedKey
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        record.writeBytes(bytes)
        assertEquals(AppLockResult.Unavailable, engine().disable("7325"))
        assertTrue(engine().enabled)
        assertTrue(record.delete())
        assertTrue(engine().enabled)
        assertFalse(engine().enable("5678", null))
        assertEquals(AppLockResult.Unavailable, engine().verify("7325"))
    }
}
