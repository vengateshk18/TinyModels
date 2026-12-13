package com.ai.tinymodels.feature.applock

import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class AppLockStatus(val failures: Int, val remainingMillis: Long, val hintAvailable: Boolean)
enum class AppLockResult { Success, Incorrect, Locked, Unavailable }

internal data class LockClock(val boot: Int, val uptime: Long) {
    init { require(boot >= 0 && uptime >= 0) }
}

/**
 * Synchronous core, called exclusively under AppLockManager's mutex. The presence of the
 * directory, not successful decryption, means locked. A missing or unreadable record
 * cannot silently turn a configured lock off. Stored only in noBackupFilesDir.
 */
internal class AppLockSecurity(
    private val root: File,
    private val key: (create: Boolean) -> SecretKey,
    private val deleteKey: () -> Unit,
    private val clock: () -> LockClock
) {
    private val directory = File(root, "app_lock")
    private val record = File(directory, "state")
    val enabled: Boolean get() = !Files.notExists(directory.toPath())

    fun enable(pin: String, hint: String?): Boolean = guarded(false) {
        if (enabled || !validPin(pin)) return@guarded false
        val text = hint?.trim()?.takeIf(String::isNotEmpty)
        if (text != null) {
            if (text.length > 100) return@guarded false
            val digits = buildString {
                text.codePoints().forEachOrdered { code ->
                    val digit = Character.digit(code, 10)
                    if (digit >= 0) append(digit)
                }
            }
            if (pin in digits) return@guarded false
        }
        // Verify the boot clock is readable before publishing a lock that requires it.
        clock()
        val secret = key(true)
        val state = Record(
            pin = sealText(secret, "pin", pin),
            hint = text?.let { sealText(secret, "hint", it) }
        )
        // Publish a complete initial record in one rename, never an empty active lock.
        val staged = Files.createTempDirectory(root.toPath(), "lock-setup-").toFile()
        try {
            write(secret, state, File(staged, "state"))
            Files.move(staged.toPath(), directory.toPath(), ATOMIC_MOVE)
            true
        } finally {
            // If activation succeeded the staging path no longer exists.
            File(staged, "state").delete()
            staged.delete()
        }
    }

    fun status(): AppLockStatus = guarded(AppLockStatus(0, 0, false)) {
        val secret = key(false)
        val state = read(secret)
        val now = clock()
        val remaining = state.remaining(now)
        if (state.duration > 0 && (remaining == 0L || now.boot != state.boot)) {
            // Persist a completed delay once, so a later reboot cannot resurrect it.
            // On a new boot, carry forward the remaining debt, not the original wait.
            write(secret, state.copy(boot = now.boot, start = now.uptime, duration = remaining))
        }
        AppLockStatus(state.failures, remaining, state.canReveal)
    }

    fun revealHint(): String? = guarded(null) {
        val secret = key(false)
        val state = read(secret)
        if (!state.canReveal) return@guarded null
        val bytes = open(secret, "hint", checkNotNull(state.hint))
        try { bytes.toString(Charsets.UTF_8) } finally { bytes.fill(0) }
    }

    fun verify(pin: String) = attempt(pin, disable = false)
    fun disable(pin: String) = attempt(pin, disable = true)

    private fun attempt(pin: String, disable: Boolean): AppLockResult = guarded(AppLockResult.Unavailable) {
        val secret = key(false)
        val state = read(secret)
        val now = clock()
        if (state.remaining(now) > 0) return@guarded AppLockResult.Locked

        // Charge before comparing. Killing the process between comparison and a disk
        // write must not give unlimited free guesses; a failed write denies access.
        val charged = state.charge(now)
        write(secret, charged)
        if (!validPin(pin) || !matches(secret, state.pin, pin)) {
            return@guarded if (charged.duration > 0) AppLockResult.Locked else AppLockResult.Incorrect
        }
        if (disable) {
            // Only a fresh correct PIN can retire the active directory.
            val retired = Files.createTempDirectory(root.toPath(), "lock-retired-")
            try {
                Files.move(directory.toPath(), retired.resolve("lock"), ATOMIC_MOVE)
                // Cleanup failure cannot make a now-disabled lock appear enabled.
                guarded(Unit) { deleteKey() }
            } finally {
                retired.resolve("lock/state").toFile().delete()
                retired.resolve("lock").toFile().delete()
                retired.toFile().delete()
            }
        } else {
            write(secret, Record(state.pin, state.hint))
        }
        AppLockResult.Success
    }

    private fun validPin(pin: String) = pin.length == 4 && pin.all { it in '0'..'9' }

    private fun matches(secret: SecretKey, encrypted: ByteArray, pin: String): Boolean {
        val expected = open(secret, "pin", encrypted)
        val candidate = pin.toByteArray()
        return try { MessageDigest.isEqual(expected, candidate) } finally {
            expected.fill(0)
            candidate.fill(0)
        }
    }

    private data class Record(
        val pin: ByteArray,
        val hint: ByteArray?,
        val failures: Int = 0,
        val boot: Int = 0,
        val start: Long = 0,
        val duration: Long = 0
    ) {
        val canReveal get() = failures >= 2 && hint != null

        fun remaining(now: LockClock): Long {
            // The wall clock is deliberately never consulted. After reboot the only
            // provable elapsed interval is uptime on the new boot.
            val elapsed = if (now.boot == boot) (now.uptime - start).coerceAtLeast(0) else now.uptime
            return (duration - elapsed).coerceAtLeast(0)
        }

        fun charge(now: LockClock): Record {
            check(failures < Int.MAX_VALUE)
            val next = failures + 1
            val penalty = when {
                next % 5 != 0 -> 0L
                next == 5 -> 10 * 60_000L
                else -> 30 * 60_000L
            }
            return copy(failures = next, boot = now.boot, start = now.uptime, duration = penalty)
        }
    }

    // PIN and hint are independent AEAD records. A third authenticated envelope binds
    // them to the attempt counters without decrypting either secret for status reads.
    private fun read(secret: SecretKey): Record {
        require(record.length() in 1L..1024L)
        val bytes = open(secret, "state", record.readBytes())
        val data = ByteBuffer.wrap(bytes)
        val failures = data.int
        val boot = data.int
        val start = data.long
        val duration = data.long
        require(failures >= 0 && boot >= 0 && start >= 0 && duration in 0..1_800_000L)
        val pin = ByteArray(12 + 4 + 16).also { data.get(it) }
        val hint = if (data.hasRemaining()) ByteArray(data.remaining()).also { data.get(it) } else null
        return Record(pin, hint, failures, boot, start, duration)
    }

    private fun write(secret: SecretKey, state: Record, destination: File = record) {
        val data = ByteBuffer.allocate(24 + state.pin.size + (state.hint?.size ?: 0))
            .putInt(state.failures).putInt(state.boot).putLong(state.start).putLong(state.duration)
            .put(state.pin)
        state.hint?.let { data.put(it) }
        val encoded = seal(secret, "state", data.array())
        val tmp = File(destination.parentFile, "state.new")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(encoded)
                out.fd.sync()
            }
            Files.move(tmp.toPath(), destination.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            tmp.delete()
        }
    }

    private fun sealText(secret: SecretKey, purpose: String, text: String): ByteArray {
        val bytes = text.toByteArray()
        return try { seal(secret, purpose, bytes) } finally { bytes.fill(0) }
    }

    private fun seal(secret: SecretKey, purpose: String, bytes: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secret)
        check(cipher.iv.size == 12)
        cipher.updateAAD("TinyModels.AppLock.v1.$purpose".toByteArray())
        return cipher.iv + cipher.doFinal(bytes)
    }

    private fun open(secret: SecretKey, purpose: String, bytes: ByteArray): ByteArray {
        require(bytes.size >= 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD("TinyModels.AppLock.v1.$purpose".toByteArray())
        return cipher.doFinal(bytes, 12, bytes.size - 12)
    }

    private inline fun <T> guarded(fallback: T, block: () -> T): T =
        try { block() } catch (_: Exception) { fallback }
}
