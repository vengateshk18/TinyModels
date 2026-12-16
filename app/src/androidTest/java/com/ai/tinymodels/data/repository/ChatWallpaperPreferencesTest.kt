package com.ai.tinymodels.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ChatWallpaper
import com.ai.tinymodels.domain.model.ThemeMode
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChatWallpaperPreferencesTest {
    @get:Rule
    val temp = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)

    private val wallpaperKey = stringPreferencesKey("chat_wallpaper_id")

    @Test
    fun applyPlainRemovesOnlyTheWallpaperKey() = withStore { repository, store ->
        val before = repository.getSettings()
        assertEquals(AppTheme.NORD, before.appTheme)
        assertEquals(ThemeMode.LIGHT, before.themeMode)
        assertFalse(before.useDynamicColor)
        assertEquals(ChatWallpaper.PLAIN, before.chatWallpaper)
        val originalPreferences = store.data.first()

        repository.setChatWallpaper(ChatWallpaper.ORBITS)
        assertEquals("orbits", store.data.first()[wallpaperKey])
        assertEquals(before.copy(chatWallpaper = ChatWallpaper.ORBITS), repository.getSettings())

        repository.setChatWallpaper(ChatWallpaper.PLAIN)
        assertNull(store.data.first()[wallpaperKey])
        assertEquals(originalPreferences, store.data.first())
        assertEquals(before, repository.getSettings())
    }

    @Test
    fun unknownIdReadsPlainWithoutRewritingIt() = withStore { repository, store ->
        store.edit { it[wallpaperKey] = "future-wallpaper" }
        assertEquals(ChatWallpaper.PLAIN, repository.getSettings().chatWallpaper)
        assertEquals("future-wallpaper", store.data.first()[wallpaperKey])
    }

    @Test
    fun resetPreferencesReturnsToPlain() = withStore { repository, store ->
        repository.setChatWallpaper(ChatWallpaper.TRAILS)
        assertEquals("trails", store.data.first()[wallpaperKey])
        repository.resetPreferences()
        assertNull(store.data.first()[wallpaperKey])
        assertEquals(ChatWallpaper.PLAIN, repository.getSettings().chatWallpaper)
    }

    private fun withStore(
        test: suspend (SettingsRepositoryImpl, DataStore<Preferences>) -> Unit
    ) = runBlocking {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope) {
                File(temp.root, "wallpaper.preferences_pb")
            }
            store.edit {
                it[stringPreferencesKey("app_theme")] = "NORD"
                it[stringPreferencesKey("theme_mode")] = "LIGHT"
                it[booleanPreferencesKey("dynamic_color")] = false
            }
            test(SettingsRepositoryImpl(store, scope), store)
        } finally {
            job.cancelAndJoin()
        }
    }
}
