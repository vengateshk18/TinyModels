package com.ai.tinymodels.feature.chat.model

internal enum class ComposerAction { VOICE, SEND, STOP, COMPACTING, FINISH_DICTATION, PROCESSING }

/** The main button has exactly one meaning, even while the icon is transitioning. */
internal object ComposerPolicy {
    const val LEVEL_COUNT = 24

    fun action(
        text: String,
        hasPhoto: Boolean,
        voiceAvailable: Boolean,
        recording: Boolean,
        processing: Boolean,
        generating: Boolean,
        compacting: Boolean,
        hasDocuments: Boolean = false
    ): ComposerAction = when {
        compacting -> ComposerAction.COMPACTING
        generating -> ComposerAction.STOP
        processing -> ComposerAction.PROCESSING
        recording -> ComposerAction.FINISH_DICTATION
        voiceAvailable && text.isBlank() && !hasPhoto && !hasDocuments -> ComposerAction.VOICE
        else -> ComposerAction.SEND
    }

    fun canSubmit(text: String, hasPhoto: Boolean, supportsVision: Boolean, ready: Boolean, hasDocuments: Boolean = false): Boolean =
        ready && (!hasPhoto || supportsVision) && (text.isNotBlank() || hasPhoto || hasDocuments)

    fun inline(widthDp: Int, heightDp: Int): Boolean = widthDp >= 500 && heightDp < 500

    /** History of delivered levels, not synthetic frequencies. Non-finite means no sample yet. */
    fun appendRms(previous: List<Float>, db: Float): List<Float> =
        if (!db.isFinite()) previous
        else previous.takeLast(LEVEL_COUNT - 1) + ((db + 2f) / 12f).coerceIn(0f, 1f)
}
