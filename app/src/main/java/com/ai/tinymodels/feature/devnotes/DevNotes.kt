package com.ai.tinymodels.feature.devnotes

import com.ai.tinymodels.core.common.TinyConstants
import org.json.JSONArray
import org.json.JSONObject

internal data class DevNoteItem(val name: String?, val text: String)

/** What one update brought. They ship inside the app, so they can be read offline. */
internal data class DevNote(
    val version: String,
    val tag: String?,
    val date: String?,
    val title: String,
    val added: List<DevNoteItem>,
    val improved: List<DevNoteItem>,
) {
    /** The update still being built has no tag on GitHub yet. */
    val released: Boolean get() = tag != null
    val url: String? get() = tag?.let { "${TinyConstants.SUPPORT_GITHUB_URL}/releases/tag/$it" }
}

internal const val DEV_NOTES_FILE = "dev_notes.json"

internal fun parseDevNotes(json: String): List<DevNote> = JSONArray(json).objects().map { note ->
    DevNote(
        version = note.getString("version"), tag = note.text("tag"), date = note.text("date"), title = note.getString("title"),
        added = note.items("new"), improved = note.items("better"),
    )
}

internal fun List<DevNote>.shownIn(debug: Boolean): List<DevNote> = filter { debug || it.released }

private fun JSONArray.objects() = List(length()) { getJSONObject(it) }
private fun JSONObject.text(key: String) = optString(key).takeIf { it.isNotBlank() }
private fun JSONObject.items(key: String) = optJSONArray(key)?.objects().orEmpty().map { DevNoteItem(it.text("name"), it.getString("text")) }
