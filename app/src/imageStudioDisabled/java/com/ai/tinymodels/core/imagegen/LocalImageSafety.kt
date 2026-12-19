package com.ai.tinymodels.core.imagegen

import android.content.Context
import java.io.File

/** Preview is not configured for release. Fail closed even if an entry point is added accidentally. */
internal object LocalImageSafety {
    @Suppress("UNUSED_PARAMETER")
    fun classify(context: Context, png: File): ImageSafetyVerdict = ImageSafetyVerdict.UNAVAILABLE
}
