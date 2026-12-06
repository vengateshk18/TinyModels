package com.ai.tinymodels.feature.home

/** Stable initial + colour identity for a model, shared by every Home surface. */
object ModelAvatar {

    /** First letter or digit of the displayed name, falling back to the short repository name. */
    fun initial(modelId: String, displayName: String? = null): String {
        val name = displayName?.takeIf { it.isNotBlank() }
            ?: modelId.substringAfterLast('/').ifBlank { modelId }
        val letter = name.firstOrNull { it.isLetterOrDigit() } ?: return "?"
        return letter.uppercase()
    }

    /**
     * Stable palette slot for a model id. Same id always maps to the same
     * colour; different ids usually differ.
     */
    fun colorIndex(modelId: String, paletteSize: Int): Int {
        if (paletteSize <= 0 || modelId.isEmpty()) return 0
        var hash = 0
        for (char in modelId) {
            hash = 31 * hash + char.code
        }
        return ((hash % paletteSize) + paletteSize) % paletteSize
    }
}
