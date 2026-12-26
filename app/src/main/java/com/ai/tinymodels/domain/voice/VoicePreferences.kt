package com.ai.tinymodels.domain.voice

import org.json.JSONException
import org.json.JSONObject

enum class CaptionSize(val key: String, val scale: Float) { SMALL("small", .8f), MEDIUM("medium", 1f), LARGE("large", 1.3f) }

/** How Voice Mode speaks and what it shows. */
data class VoicePreferences(
    /** Empty for the best match, "phone:<name>" for a voice of the phone, "natural:F1" for a downloaded one. */
    val voiceId: String = "",
    val speed: Float = 1f,
    val pitch: Float = 1f,
    val tone: VoiceTone = VoiceTone.NATURAL,
    val captions: Boolean = true,
    val captionSize: CaptionSize = CaptionSize.MEDIUM,
    val inputLanguage: String = ""
) {
    fun encode(): String = JSONObject().put("voice", voiceId).put("speed", speed.toDouble()).put("pitch", pitch.toDouble())
        .put("tone", tone.key).put("captions", captions).put("size", captionSize.key).put("inputLanguage", inputLanguage).toString()

    companion object {
        const val MIN_RATE = .5f
        const val MAX_RATE = 2f

        fun decode(text: String?): VoicePreferences {
            if (text == null) return VoicePreferences()
            return try {
                val json = JSONObject(text)
                fun rate(name: String) = json.optDouble(name, 1.0).toFloat().takeIf(Float::isFinite)?.coerceIn(MIN_RATE, MAX_RATE) ?: 1f
                VoicePreferences(
                    json.optString("voice"), rate("speed"), rate("pitch"), VoiceTone.from(json.optString("tone")),
                    json.optBoolean("captions", true),
                    CaptionSize.entries.firstOrNull { it.key == json.optString("size") } ?: CaptionSize.MEDIUM,
                    json.optString("inputLanguage").takeIf { ReplyLanguage.of(it) != null }.orEmpty()
                )
            } catch (_: JSONException) {
                VoicePreferences()
            }
        }
    }
}
