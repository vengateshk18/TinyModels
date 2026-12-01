package com.ai.tinymodels.domain.model

/**
 * Which model containers this build can actually run.
 *
 * `.task` (MediaPipe) and `.tflite` runtimes were removed from the app, so
 * those files must be blocked at the download and import boundaries instead of
 * being stored and then failing later with an opaque native error.
 *
 * Kept pure so the download guard, the import guard and the UI warning all
 * share one rule, pinned by [ModelFilePolicyTest].
 */
object ModelFilePolicy {

    /** Extensions this build can execute. Mirrors [MODEL_FILE_EXTENSIONS]. */
    val supportedExtensions: List<String> = MODEL_FILE_EXTENSIONS

    /** Model containers that are recognized but cannot run in this build. */
    val unsupportedExtensions: List<String> = listOf(".task", ".tflite")

    fun isRunnable(fileName: String): Boolean =
        supportedExtensions.any { fileName.endsWith(it, ignoreCase = true) }

    fun isKnownUnsupported(fileName: String): Boolean =
        unsupportedExtensions.any { fileName.endsWith(it, ignoreCase = true) }
}
