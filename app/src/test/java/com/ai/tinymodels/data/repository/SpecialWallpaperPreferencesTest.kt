package com.ai.tinymodels.data.repository

import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.edit
import com.ai.tinymodels.domain.model.TinyShell
import com.ai.tinymodels.domain.model.TinyMotion
import com.ai.tinymodels.domain.model.TinyLook
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.ai.tinymodels.domain.model.ChatWallpaper
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SpecialWallpaperPreferencesTest {
    @get:Rule val temp = TemporaryFolder()
    private val day = 24 * 60 * 60 * 1000L
    private val epoch = 1_000L

    private fun TestScope.repository(): SettingsRepositoryImpl {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) {
            File(temp.root, "settings.preferences_pb")
        }
        return SettingsRepositoryImpl(store, backgroundScope) { epoch + testScheduler.currentTime }
    }

    @Test fun `a locked special background cannot be applied`() = runTest {
        val repository = repository()
        repository.setChatWallpaper(ChatWallpaper.BOTANY)
        repository.setChatWallpaper(ChatWallpaper.GALAXY)
        assertEquals(ChatWallpaper.BOTANY, repository.getSettings().chatWallpaper)
    }

    @Test fun `the reward applies the background and brings the old one back after a day`() = runTest {
        val repository = repository()
        repository.setChatWallpaper(ChatWallpaper.BOTANY)
        repository.unlockSpecialWallpaper(ChatWallpaper.GALAXY)
        runCurrent()
        val unlocked = repository.getSettings()
        assertEquals(ChatWallpaper.GALAXY, unlocked.chatWallpaper)
        assertEquals(epoch + day, unlocked.specialWallpapersUntil)

        // The other special backgrounds come with it.
        repository.setChatWallpaper(ChatWallpaper.SNOW)
        runCurrent()
        assertEquals(ChatWallpaper.SNOW, repository.settings.value.chatWallpaper)

        advanceTimeBy(day - 1)
        runCurrent()
        assertEquals(ChatWallpaper.SNOW, repository.settings.value.chatWallpaper)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(ChatWallpaper.BOTANY, repository.settings.value.chatWallpaper)
        assertEquals(ChatWallpaper.BOTANY, repository.getSettings().chatWallpaper)
        assertEquals(0L, repository.getSettings().specialWallpapersUntil)
    }

    @Test fun `choosing a free background during the day replaces the special one`() = runTest {
        val repository = repository()
        repository.unlockSpecialWallpaper(ChatWallpaper.ORIGAMI)
        repository.setChatWallpaper(ChatWallpaper.PLAIN)
        assertEquals(ChatWallpaper.PLAIN, repository.getSettings().chatWallpaper)
        assertEquals(epoch + day, repository.getSettings().specialWallpapersUntil)
    }

    @Test fun `a background chosen while it was free stays, and comes back after a day with another`() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) { File(temp.root, "old.preferences_pb") }
        store.edit { it[stringPreferencesKey("chat_wallpaper_id")] = "waves" }
        val repository = SettingsRepositoryImpl(store, backgroundScope) { epoch + testScheduler.currentTime }
        assertEquals(ChatWallpaper.WAVES, repository.getSettings().chatWallpaper)
        repository.unlockSpecialWallpaper(ChatWallpaper.PAWS)
        assertEquals(ChatWallpaper.PAWS, repository.getSettings().chatWallpaper)
        advanceTimeBy(day)
        runCurrent()
        assertEquals(ChatWallpaper.WAVES, repository.settings.value.chatWallpaper)
    }

    @Test fun `one ad opens Tiny's colours and movements for a day`() = runTest {
        val repository = repository()
        repository.unlockTiny()
        runCurrent()
        assertEquals(epoch + day, repository.settings.value.tinyLookUntil)
        repository.setTiny(TinyLook(TinyShell.MINT, motion = TinyMotion.CALM))
        advanceTimeBy(day)
        runCurrent()
        assertEquals(0L, repository.settings.value.tinyLookUntil)
        assertEquals("what was chosen stays", TinyLook(TinyShell.MINT, motion = TinyMotion.CALM), repository.settings.value.tiny)
    }

    @Test fun `only a change to something else costs an ad`() {
        val look = TinyLook(TinyShell.MINT, motion = TinyMotion.CALM)
        assertEquals(listOf(TinyShell.THEME, TinyShell.MINT), TinyShell.entries.filterNot { look.locked(it, 0L) })
        assertEquals(listOf(TinyMotion.FULL, TinyMotion.CALM), TinyMotion.entries.filterNot { look.locked(it, 0L) })
        assertEquals(TinyShell.entries.toList(), TinyShell.entries.filterNot { look.locked(it, 5L) })
    }
}
