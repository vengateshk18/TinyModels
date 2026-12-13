package com.ai.tinymodels.feature.chat.model

/** Preserve the exact saved Double when the Float slider hasn't moved (or was moved back). */
internal fun samplerValue(original: Double, draft: Float): Double =
    if (draft == original.toFloat()) original else draft.toDouble()
