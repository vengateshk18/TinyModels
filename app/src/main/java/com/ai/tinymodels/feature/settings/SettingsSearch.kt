package com.ai.tinymodels.feature.settings

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import java.text.Normalizer

/** True when every word of [query] is somewhere in [texts]. Case, hyphens and Latin accents do not matter. */
internal fun settingMatches(query: String, texts: List<String?>): Boolean {
    val words = query.plain().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val all = texts.filterNotNull().joinToString("\n").plain()
    return words.all { it in all }
}

// Only the Latin accent block: signs in Tamil, Hindi and Japanese change the word itself.
private val accents = Regex("[\\u0300-\\u036F]")
private val hyphens = Regex("[-\\u2010\\u2011]")
private fun String.plain() = Normalizer.normalize(this, Normalizer.Form.NFD).replace(accents, "").replace(hyphens, "").lowercase()

/**
 * The search on the Settings page. Rows ask [matches] and report themselves with [found], so a new
 * setting can be searched without being listed anywhere else.
 */
internal class SettingsSearch(val query: String) {
    private val rows = mutableStateMapOf<Any, Unit>()
    val nothingFound: Boolean get() = rows.isEmpty()
    fun matches(texts: List<String?>): Boolean = settingMatches(query, texts)
    fun found(row: Any) { rows[row] = Unit }
    fun gone(row: Any) { rows.remove(row) }
}

/** Set only while someone is searching; other screens that use the same rows never see it. */
internal val LocalSettingsSearch = staticCompositionLocalOf<SettingsSearch?> { null }

/** Title of the section a row sits in, so searching for "privacy" finds the whole section. */
internal val LocalSettingsSection = staticCompositionLocalOf<String?> { null }
