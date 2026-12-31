package com.ai.tinymodels.core.ads

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal fun nativeRequestAllowed(eligible: Boolean, online: Boolean, resumed: Boolean, consent: Boolean) =
    eligible && online && resumed && consent

/** One request per mounted, eligible slot. All callbacks run on the main thread. */
internal class NativeAdLease<T : Any>(
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val destroy: (T) -> Unit,
) {
    private var requested = false
    private var closed = false
    private var held: T? = null
    private var loadedAt = 0L
    private val mounted = MutableStateFlow<T?>(null)
    val creative = mounted.asStateFlow()
    private val coming = MutableStateFlow(true)

    /** True until an ad is there or none will come, so room can be kept for it. */
    val awaited = coming.asStateFlow()

    fun failed() {
        coming.value = false
    }

    fun expired() = held != null && nowMs() - loadedAt >= 60 * 60 * 1_000L

    fun resumeAndClaimRequest(): Boolean {
        if (closed) return false
        if (expired()) {
            clear()
            requested = false
            coming.value = true
        }
        mounted.value = held
        if (requested) return false
        requested = true
        return true
    }

    fun received(ad: T, resumed: Boolean) {
        if (closed || held != null) {
            destroy(ad)
            return
        }
        loadedAt = nowMs()
        held = ad
        coming.value = false
        if (resumed) mounted.value = ad
    }

    fun close() {
        closed = true
        clear()
    }

    private fun clear() {
        mounted.value = null
        held?.let(destroy)
        held = null
    }
}
