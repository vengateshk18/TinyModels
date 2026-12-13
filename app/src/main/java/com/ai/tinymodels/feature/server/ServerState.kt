package com.ai.tinymodels.feature.server

internal data class ServerModel(val id: String, val name: String, val path: String)

internal enum class ServerAccess { PHONE, WIFI, INTERNET }

internal enum class ServerFailure { NO_WIFI, START_FAILED, RELAY_FAILED, MODEL_BUSY, MODEL_UNAVAILABLE }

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
        val expiresAtElapsedMs: Long? = null,
    ) : ServerState
    data class Failed(val reason: ServerFailure) : ServerState
}
