package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.data.imagegen.GeneratedImage

/** A selection follows its ID, never its grid position after an insert or delete. */
internal class ImageGallerySnapshot(records: List<GeneratedImage>) {
    val entries = records.sortedWith(compareByDescending<GeneratedImage> { it.createdAt }.thenBy { it.id })
    val bytes = records.sumOf { it.sizeBytes }
    private val byId = entries.associateBy { it.id }

    fun find(id: String?): GeneratedImage? = id?.let { byId[it] }

    /** Capture the IDs at confirmation time. A background render can finish while the dialog is open. */
    fun deletionIds(): List<String> = byId.keys.toList()
    fun stillPresent(confirmed: List<String>): List<String> = confirmed.filter(byId::containsKey)
}
