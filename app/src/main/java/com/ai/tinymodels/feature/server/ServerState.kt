package com.ai.tinymodels.feature.server

import com.ai.tinymodels.domain.model.DownloadedModelFile

internal data class ServerModel(val file: DownloadedModelFile, val path: String) {
    val id: String get() = serverModelId(file.fileName)
    val name: String get() = file.modelId.substringAfterLast('/')
}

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
