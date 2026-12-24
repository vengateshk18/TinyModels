package com.ai.tinymodels.data.imagegen.hub

/** Charge before opening a socket, including concurrent and failed attempts. */
internal class HubImageProbeBudget(private var bytes: Int, private var requests: Int) {
    @Synchronized
    fun claim(rangeBytes: Int): Boolean {
        require(rangeBytes > 0)
        if (requests <= 0 || rangeBytes > bytes) return false
        bytes -= rangeBytes
        requests--
        return true
    }
}
