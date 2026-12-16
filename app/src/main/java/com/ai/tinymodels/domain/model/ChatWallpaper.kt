package com.ai.tinymodels.domain.model

/** Stable on-disk IDs for the shared text-chat backdrop, independent of the app palette. */
enum class ChatWallpaper(val id: String) {
    PLAIN("plain"),
    ORBITS("orbits"),
    BOTANY("botany"),
    CIRCUITS("circuits"),
    NOTEBOOK("notebook"),
    PAWS("paws"),
    WAVES("waves"),
    PIXELS("pixels"),
    TRAILS("trails");

    companion object {
        fun fromId(id: String?): ChatWallpaper = entries.firstOrNull { it.id == id } ?: PLAIN
    }
}
