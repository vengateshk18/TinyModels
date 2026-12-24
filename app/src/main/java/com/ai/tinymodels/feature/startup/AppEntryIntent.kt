package com.ai.tinymodels.feature.startup

import android.content.Context
import android.content.Intent

/** Targets the private activity alias that stays enabled through launcher icon changes. */
internal fun appEntryIntent(context: Context): Intent =
    Intent().setClassName(context.packageName, "com.ai.tinymodels.AppEntry")
