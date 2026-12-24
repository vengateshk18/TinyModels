package com.ai.tinymodels.core.ui

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/** Small vibrations that confirm a touch. Android plays none of them when the user switched touch feedback off. */
class Haptics internal constructor(private val view: View) {
    /** Something was picked or dropped. */
    fun tick() = play(HapticFeedbackConstants.CLOCK_TICK)
    /** Something worked: a message left, a puzzle is solved. */
    fun success() = play(if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK)
    /** That did not work. */
    fun wrong() = play(if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)

    private fun play(kind: Int) { view.performHapticFeedback(kind) }
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    return remember(view) { Haptics(view) }
}
