package com.ai.tinymodels.feature.imagegen

import java.util.UUID

internal enum class ImageReportCategory(val wireName: String) {
    SEXUAL("sexual"), VIOLENT("violent"), HARMFUL("harmful"), OTHER("other")
}

/** True means the report was acknowledged by the server, never simply queued locally. */
internal fun interface ImageReportTransport {
    suspend fun submit(report: ImageContentReport): Boolean
}

/** Contains no image, prompt, seed, path, user data, or session credentials. */
internal data class ImageContentReport(
    val id: UUID,
    val category: ImageReportCategory,
    val modelId: String,
    val appVersion: String,
) {
    /** The same UUID binds both writes. The anonymous UID is used only as the throttle document key. */
    fun firestoreWrites(anonymousUid: String, serverTimestamp: Any): List<ImageReportWrite> {
        require(AUTH_UID.matches(anonymousUid))
        return listOf(
            ImageReportWrite("imageReports", id.toString(), mapOf(
                "category" to category.wireName,
                "model" to publicLabel(modelId),
                "appVersion" to publicLabel(appVersion),
                "receivedAt" to serverTimestamp,
            )),
            ImageReportWrite("reportThrottle", anonymousUid, mapOf(
                "lastReportId" to id.toString(),
                "receivedAt" to serverTimestamp,
            )),
        )
    }

    private fun publicLabel(value: String) = value.takeIf(PUBLIC_LABEL::matches) ?: "unknown"

    private companion object {
        val PUBLIC_LABEL = Regex("[A-Za-z0-9._+-]{1,128}")
        val AUTH_UID = Regex("[A-Za-z0-9_-]{1,128}")
    }
}

internal data class ImageReportWrite(val collection: String, val documentId: String, val fields: Map<String, Any>)
