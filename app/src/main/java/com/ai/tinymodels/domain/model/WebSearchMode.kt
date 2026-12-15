package com.ai.tinymodels.domain.model

/** Global search permission and frequency; the chat still controls its own opt-in. */
enum class WebSearchMode(val enabled: Boolean, val always: Boolean) {
    OFF(false, false),
    WHEN_NEEDED(true, false),
    ALWAYS(true, true)
}

val AppSettings.webSearchMode: WebSearchMode
    get() = when {
        !webSearchEnabled -> WebSearchMode.OFF
        webSearchAlways -> WebSearchMode.ALWAYS
        else -> WebSearchMode.WHEN_NEEDED
    }
