package com.ai.tinymodels.feature.imagegen

import android.content.Context

/** Debug and ordinary release builds never ship or initialize the Firebase reporting SDK. */
internal fun configuredImageReportTransport(@Suppress("UNUSED_PARAMETER") context: Context): ImageReportTransport? = null
