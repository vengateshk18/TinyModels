package com.ai.tinymodels.feature.chat.wallpaper

import com.ai.tinymodels.feature.chat.model.ModelChipState

internal fun showsChatWallpaper(
    hasDownloadedModels: Boolean,
    model: ModelChipState,
    hasMessages: Boolean
): Boolean = hasDownloadedModels &&
    model !is ModelChipState.NotSelected &&
    (hasMessages || model is ModelChipState.Ready)
