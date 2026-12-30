package com.ai.tinymodels.feature.server

import com.ai.tinymodels.domain.model.DownloadedModelFile

internal data class ServerModel(
    val file: DownloadedModelFile,
    val path: String,
    val embeddedTitle: String? = null,
    val quantization: String? = serverQuantization(file.fileName),
) {
    // Stable across devices, even if two repositories ship the same basename.
    // The host filesystem path is never part of the public catalog identity.
    val id: String = serverModelId(file.fileName) + "-" + java.util.UUID.nameUUIDFromBytes(
        (file.modelId + "\u0000" + file.fileName).toByteArray(Charsets.UTF_8)
    ).toString()
    val name: String get() = serverDisplayName(file, embeddedTitle)
}

internal enum class ServerAccess { PHONE, WIFI, INTERNET }

internal enum class ServerFailure { NO_WIFI, START_FAILED, RELAY_FAILED, MODEL_BUSY, MODEL_UNAVAILABLE, TOO_HOT, LOW_MEMORY }

internal sealed interface ServerState {
    data object Idle : ServerState
    data object Starting : ServerState
    data object Connecting : ServerState
    data object Stopping : ServerState
    class Running(
        val baseUrl: String,
        val modelId: String,
        val apiKey: String,
        val access: ServerAccess,
        val clock: ServerClock? = null,
        /** The Wi-Fi is gone for a moment. Sharing goes on when the same one comes back in time. */
        val wifiLost: Boolean = false,
    ) : ServerState {
        val expiresAtElapsedMs: Long? get() = clock?.endsAt

        fun with(modelId: String = this.modelId, apiKey: String = this.apiKey, clock: ServerClock? = this.clock, wifiLost: Boolean = this.wifiLost) =
            Running(baseUrl, modelId, apiKey, access, clock, wifiLost)
    }
    data class Failed(val reason: ServerFailure, val model: ServerModel? = null) : ServerState
}

internal val ServerState.ownsRuntime: Boolean
    get() = this is ServerState.Running || this == ServerState.Starting ||
        this == ServerState.Connecting || this == ServerState.Stopping
