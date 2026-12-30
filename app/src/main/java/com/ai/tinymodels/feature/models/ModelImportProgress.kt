package com.ai.tinymodels.feature.models

data class ModelImportProgress(
    val bytesCopied: Long,
    val totalBytes: Long,
    /** The file's own name, once it is known. */
    val name: String? = null
) {
    val percent: Int?
        get() = if (totalBytes > 0L) {
            ((bytesCopied.coerceAtMost(totalBytes) * 100L) / totalBytes).toInt().coerceIn(0, 100)
        } else {
            null
        }
}
