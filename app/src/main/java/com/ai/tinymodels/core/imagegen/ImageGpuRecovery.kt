package com.ai.tinymodels.core.imagegen

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Why pictures are made on the CPU although the GPU was wanted. */
internal enum class ImageGpuNotice { /** Until the app starts again. */ FAILED, /** The choice was changed to CPU. */ CRASHED }

/** One app that ended during GPU work may have been swiped away or updated. Two in a row point to the driver. */
private const val ENDED_IN_A_ROW = 2

/**
 * Process-wide circuit breaker plus a durable crash marker. No model, prompt,
 * request or user identifier is stored. A previous process that vanished before
 * closing its native GPU context leaves the marker behind. The marker holds how many
 * processes in a row had already ended that way when its own GPU work began.
 */
@Singleton
internal class ImageGpuRecovery internal constructor(private val marker: File) {
    @Inject constructor(@ApplicationContext context: Context) :
        this(File(context.noBackupFilesDir, "image-gpu-in-progress"))

    private var ended = if (marker.exists()) endedBefore() + 1 else 0
    private var abandoned = ended >= ENDED_IN_A_ROW
    private var quarantined = abandoned
    private var active = false
    private val mutableNotice = MutableStateFlow(ImageGpuNotice.CRASHED.takeIf { abandoned })
    /** Why the GPU is not used although it was chosen, or null. */
    val notice: StateFlow<ImageGpuNotice?> = mutableNotice.asStateFlow()

    private fun endedBefore(): Int = try {
        marker.readText().trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
    } catch (_: IOException) {
        ENDED_IN_A_ROW // Unreadable: assume the worst.
    }

    private fun block() {
        quarantined = true
        if (mutableNotice.value == null) mutableNotice.value = ImageGpuNotice.FAILED
    }

    @Synchronized fun hasAbandonedAttempt(): Boolean = abandoned
    @Synchronized fun isQuarantined(): Boolean = quarantined

    /** A stale marker is cleared only when the CPU preference has been written. */
    suspend fun recoverAfterCrash(persistCpu: suspend () -> Unit) {
        if (hasAbandonedAttempt()) {
            persistCpu()
            acknowledgeAbandonedAttempt()
        }
    }

    /** Call only after the user preference was durably changed back to CPU. */
    @Synchronized fun acknowledgeAbandonedAttempt() {
        if (!abandoned) return
        if (!marker.exists() || marker.delete()) abandoned = false
        // Current process remains quarantined regardless of deletion.
    }

    /**
     * Write and sync before any native GPU call, even initial driver probing.
     * Failure to write the marker is a CPU fallback, not permission to risk a crash loop.
     */
    @Synchronized fun begin(): Boolean {
        if (quarantined || active) {
            block()
            return false
        }
        return try {
            val parent = checkNotNull(marker.parentFile)
            if (!parent.isDirectory && !parent.mkdirs()) error("Cannot create GPU guard directory")
            FileOutputStream(marker).use {
                it.write(ended.toString().toByteArray())
                it.fd.sync()
            }
            active = true
            true
        } catch (_: Exception) {
            block()
            false
        }
    }

    /** Only after native context close returned. A failed close must leave the marker. */
    @Synchronized fun finish(quarantine: Boolean) {
        if (!active) return
        active = false
        ended = 0
        if (quarantine) block()
        if (!marker.delete() && marker.exists()) block()
    }

    @Synchronized fun closeDidNotComplete() {
        block()
        // Intentionally leave the marker for the next process.
    }
}
