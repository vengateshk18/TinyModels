package com.ai.tinymodels.feature.chat.wallpaper

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.model.ChatWallpaper

@get:StringRes
internal val ChatWallpaper.labelRes: Int
    get() = when (this) {
        ChatWallpaper.PLAIN -> R.string.settings_chat_background_plain
        ChatWallpaper.ORBITS -> R.string.settings_chat_background_orbits
        ChatWallpaper.BOTANY -> R.string.settings_chat_background_botany
        ChatWallpaper.CIRCUITS -> R.string.settings_chat_background_circuits
        ChatWallpaper.NOTEBOOK -> R.string.settings_chat_background_notebook
        ChatWallpaper.PAWS -> R.string.settings_chat_background_paws
        ChatWallpaper.WAVES -> R.string.settings_chat_background_waves
        ChatWallpaper.PIXELS -> R.string.settings_chat_background_pixels
        ChatWallpaper.TRAILS -> R.string.settings_chat_background_trails
        ChatWallpaper.GALAXY -> R.string.settings_chat_background_galaxy
        ChatWallpaper.SNOW -> R.string.settings_chat_background_snow
        ChatWallpaper.ORIGAMI -> R.string.settings_chat_background_origami
    }

/**
 * The chat_pattern_* masks are original TinyModels line art, distributed
 * under the project's MIT license (see LICENSE, © 2026 Vengatesh K).
 */
@get:DrawableRes
internal val ChatWallpaper.tileRes: Int?
    get() = when (this) {
        ChatWallpaper.PLAIN -> null
        ChatWallpaper.ORBITS -> R.drawable.chat_pattern_orbits
        ChatWallpaper.BOTANY -> R.drawable.chat_pattern_botany
        ChatWallpaper.CIRCUITS -> R.drawable.chat_pattern_circuits
        ChatWallpaper.NOTEBOOK -> R.drawable.chat_pattern_notebook
        ChatWallpaper.PAWS -> R.drawable.chat_pattern_paws
        ChatWallpaper.WAVES -> R.drawable.chat_pattern_waves
        ChatWallpaper.PIXELS -> R.drawable.chat_pattern_pixels
        ChatWallpaper.TRAILS -> R.drawable.chat_pattern_trails
        ChatWallpaper.GALAXY -> R.drawable.chat_pattern_galaxy
        ChatWallpaper.SNOW -> R.drawable.chat_pattern_snow
        ChatWallpaper.ORIGAMI -> R.drawable.chat_pattern_origami
    }
