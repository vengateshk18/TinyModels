package com.ai.tinymodels.feature.models

data class ModelImportProgress(
    val bytesCopied: Long,
    val totalBytes: Long
) {
    val percent: Int?
        get() = if (totalBytes > 0L) {
            ((bytesCopied.coerceAtMost(totalBytes) * 100L) / totalBytes).toInt().coerceIn(0, 100)
        } else {
            null
        }
}
