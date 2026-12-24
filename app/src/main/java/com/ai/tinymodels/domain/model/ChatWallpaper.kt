package com.ai.tinymodels.domain.model

/**
 * Stable on-disk IDs for the shared text-chat backdrop, independent of the app palette.
 * [special] ones are extras a reward ad unlocks for a day; the others are always free.
 */
enum class ChatWallpaper(val id: String, val special: Boolean = false) {
    PLAIN("plain"),
    ORBITS("orbits"),
    BOTANY("botany"),
    CIRCUITS("circuits"),
    NOTEBOOK("notebook"),
    PAWS("paws"),
    WAVES("waves"),
    PIXELS("pixels"),
    TRAILS("trails"),
    GALAXY("galaxy", special = true),
    SNOW("snow", special = true),
    ORIGAMI("origami", special = true);

    companion object {
        fun fromId(id: String?): ChatWallpaper = entries.firstOrNull { it.id == id } ?: PLAIN
    }
}
