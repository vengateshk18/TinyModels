package com.ai.tinymodels.data.discover

import org.json.JSONArray
import java.io.IOException
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Papers the user kept, with everything needed to show them offline. Not part of the cache, so it is never cleaned up. */
internal class SavedPapers(private val file: File) {
    private val entries = MutableStateFlow(read())
    val papers: StateFlow<List<DiscoverEntry>> = entries.asStateFlow()

    fun all(): List<DiscoverEntry> = entries.value

    fun set(paper: DiscoverEntry, saved: Boolean) = synchronized(this) {
        val others = entries.value.filter { it.id != paper.id }
        val next = if (saved) listOf(paper) + others else others
        file.parentFile?.mkdirs()
        // Replaced in one step, so a crash cannot leave half a list.
        val fresh = File(file.path + ".new")
        fresh.writeText(JSONArray(next.map(DiscoverEntryJson::encode)).toString())
        if (!fresh.renameTo(file)) throw IOException("Could not save the list")
        entries.value = next
    }

    private fun read(): List<DiscoverEntry> = runCatching {
        val items = JSONArray(file.readText())
        List(items.length()) { DiscoverEntryJson.decode(items.getJSONObject(it)) }
    }.getOrDefault(emptyList())
}
