package com.ai.tinymodels.feature.server

/** A stale explicit choice must not silently expose a different model. */
internal fun selectedServerModel(models: List<ServerModel>, path: String?): ServerModel? =
    if (path == null) models.firstOrNull() else models.firstOrNull { it.path == path }

private val unsafeIdCharacters = Regex("[^A-Za-z0-9._-]+")

/** Expose one URL segment, never a local directory or repository path. */
internal fun serverModelId(fileName: String): String =
    fileName.substringAfterLast('/').substringBeforeLast('.')
        .replace(unsafeIdCharacters, "-").take(64).trim('.', '-', '_').ifEmpty { "model" }

internal fun serverCountdown(remainingMs: Long): String {
    val seconds = (remainingMs.coerceAtLeast(0L) + 999L) / 1_000L
    return (seconds / 60).toString().padStart(2, '0') + ":" +
        (seconds % 60).toString().padStart(2, '0')
}

/** Android 17 requires a live LAN grant for inbound Wi-Fi connections only. */
internal fun allowedToShare(access: ServerAccess, api: Int, localNetworkGranted: Boolean): Boolean =
    access != ServerAccess.WIFI || api < 37 || localNetworkGranted
