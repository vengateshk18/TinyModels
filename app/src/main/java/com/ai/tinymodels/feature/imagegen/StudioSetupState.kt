package com.ai.tinymodels.feature.imagegen

/** A requested install does not change the draft or select an unverified file. */
internal data class StudioModelSelection(val currentId: String? = null, val pendingId: String? = null) {
    fun choose(id: String) = StudioModelSelection(id)

    fun afterInstall(verifiedIds: List<String>): StudioModelSelection =
        if (pendingId != null && pendingId in verifiedIds) choose(pendingId) else this
}

internal data class StudioTransferBytes(val downloaded: Long, val total: Long) {
    val fraction: Float?
        get() = if (total > 0L) downloaded.coerceIn(0L, total).toFloat() / total.toFloat() else null
}
