package com.ai.tinymodels.feature.server

internal fun serverGuideUsesTwoColumns(availableWidthDp: Int, fontScale: Float): Boolean =
    availableWidthDp >= 680 && fontScale <= 1.5f

internal enum class GuidePage { SETUP, API, HELP }

internal enum class GuideEndpoint(val anchor: String, val path: String) {
    MODELS("list-models", "GET /v1/models"),
    MODEL("get-model", "GET /v1/models/{id}"),
    CHAT("chat-completions", "POST /v1/chat/completions");

    fun command(stream: Boolean) = when (this) {
        MODELS -> "list"
        MODEL -> "model"
        CHAT -> if (stream) "stream" else "chat"
    }
}
