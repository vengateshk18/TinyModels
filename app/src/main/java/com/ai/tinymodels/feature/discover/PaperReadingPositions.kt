package com.ai.tinymodels.feature.discover

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** The last page a reader saw in each downloaded paper. Writes happen once per settled page, not per frame. */
@Singleton
internal class PaperReadingPositions @Inject constructor(@ApplicationContext context: Context) {
    private val preferences by lazy { context.getSharedPreferences("discover_pdf_positions", Context.MODE_PRIVATE) }
    private val changes = MutableStateFlow(0)
    val updates: StateFlow<Int> = changes.asStateFlow()

    fun count(): Int = preferences.all.keys.count { !it.endsWith("#pages") }

    fun clearPositions() {
        check(preferences.edit().clear().commit())
        changes.update { it + 1 }
    }

    fun page(id: String): Int = preferences.getInt(id, 0)

    fun position(id: String): PdfReadingPosition? {
        val count = preferences.getInt(countKey(id), 0)
        if (count <= 0) return null
        return PdfReadingPosition(preferences.getInt(id, 0).coerceIn(0, count - 1), count)
    }

    fun save(id: String, page: Int, pageCount: Int) {
        if (preferences.getInt(id, -1) == page && preferences.getInt(countKey(id), -1) == pageCount) return
        preferences.edit().putInt(id, page).putInt(countKey(id), pageCount).apply()
        changes.update { it + 1 }
    }

    fun forget(id: String) {
        preferences.edit().remove(id).remove(countKey(id)).apply()
        changes.update { it + 1 }
    }

    private fun countKey(id: String) = "$id#pages"
}
