package com.ai.tinymodels.data.imagegen.hub

import android.content.Context
import com.ai.tinymodels.domain.model.ImageModelFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Compatibility only, not authorization. Pin keys include the exact artifact digest. */
internal class HubImageHeaderCache(context: Context) {
    private val prefs = context.getSharedPreferences("hub_image_gguf_compatibility_v1", Context.MODE_PRIVATE)
    private val lock = Any()

    suspend fun family(key: String): ImageModelFamily? = withContext(Dispatchers.IO) {
        val raw = prefs.getString(key, null) ?: return@withContext null
        if (raw.substringBefore(':').toLongOrNull()?.let(::isCurrent) != true) return@withContext null
        val family = raw.substringAfter(':')
        ImageModelFamily.entries.firstOrNull { it.name == family && it in ALLOWED }
    }

    suspend fun put(values: Map<String, ImageModelFamily>) = withContext(Dispatchers.IO) {
        if (values.isEmpty()) return@withContext
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val valuesToWrite = prefs.all.mapNotNull { (key, raw) ->
                val timestamp = (raw as? String)?.substringBefore(':')?.toLongOrNull()
                if (timestamp == null || !isCurrent(timestamp) || key in values) null else key to timestamp
            }.sortedByDescending { it.second }.take(MAX - values.size).mapTo(mutableSetOf()) { it.first }
            val editor = prefs.edit()
            prefs.all.keys.filterNot { it in valuesToWrite }.forEach(editor::remove)
            values.forEach { (id, family) -> editor.putString(id, "$now:${family.name}") }
            editor.apply()
        }
    }

    private fun isCurrent(timestamp: Long): Boolean =
        timestamp in (System.currentTimeMillis() - WEEK)..System.currentTimeMillis()

    companion object {
        private const val WEEK = 7L * 24 * 60 * 60 * 1000
        private const val MAX = 500
        private val ALLOWED = setOf(ImageModelFamily.SD15, ImageModelFamily.SD15_LCM, ImageModelFamily.SDXS)
    }
}
