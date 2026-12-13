package com.ai.tinymodels.feature.applock

internal enum class PinStep { Intro, Create, Confirm, Hint, Enter, DisablePrompt }

/** Ephemeral UI state only. Never put this in a Bundle or saved state handle. */
internal data class PinEntry(
    val step: PinStep,
    val digits: String = "",
    val original: String = "",
    val mismatch: Boolean = false,
) {
    val ready get() = step == PinStep.Enter && digits.length == 4

    fun startSetup() = if (step == PinStep.Intro) PinEntry(PinStep.Create) else this

    val setupIndex: Int? get() = when (step) {
        PinStep.Create -> 0
        PinStep.Confirm -> 1
        PinStep.Hint -> 2
        else -> null
    }

    fun requestDisable() = if (step == PinStep.DisablePrompt) PinEntry(PinStep.Enter) else this

    fun digit(key: Char): PinEntry {
        if (key !in '0'..'9' || ready) return this
        if (step != PinStep.Create && step != PinStep.Confirm && step != PinStep.Enter) return this
        val next = digits + key
        return when {
            next.length < 4 || step == PinStep.Enter -> copy(digits = next, mismatch = false)
            step == PinStep.Create -> PinEntry(PinStep.Confirm, original = next)
            next == original -> PinEntry(PinStep.Hint, original = original)
            else -> copy(digits = "", mismatch = true)
        }
    }

    fun erase() = copy(digits = digits.dropLast(1), mismatch = false)

    fun acceptsHint(hint: String): Boolean {
        if (step != PinStep.Hint || hint.length > 100) return false
        val numbers = buildString {
            hint.codePoints().forEachOrdered { code ->
                val digit = Character.digit(code, 10)
                if (digit >= 0) append(digit)
            }
        }
        return original !in numbers
    }

    override fun toString() = "PinEntry(step=$step)"
}

internal fun canRequestHint(failures: Int, hintAvailable: Boolean) = failures >= 2 && hintAvailable

internal fun secondsLeft(millis: Long) = if (millis <= 0L) 0L else (millis - 1L) / 1000L + 1L

internal fun cooldownText(seconds: Long): String =
    "${(seconds / 60).toString().padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')}"

/** The lock manager enforces the deadline; this fraction is purely visual. */
internal fun cooldownProgress(failures: Int, remainingMillis: Long): Float {
    val duration = if (failures >= 10) 1_800_000f else 600_000f
    return (remainingMillis / duration).coerceIn(0f, 1f)
}

/** Based on available space after insets, not physical device orientation. */
internal class PinLayout(widthDp: Int, heightDp: Int, fontScale: Float) {
    val split = widthDp >= 600 && (widthDp >= 840 || widthDp > heightDp * 1.1f)
    val compact = widthDp < 340 || heightDp < 650 || fontScale > 1.2f
}
