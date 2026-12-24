package com.ai.tinymodels.data.repository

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
        repository.setChatWallpaper(ChatWallpaper.WAVES)
        repository.setChatWallpaper(ChatWallpaper.GALAXY)
        assertEquals(ChatWallpaper.WAVES, repository.getSettings().chatWallpaper)
    }

    @Test fun `the reward applies the background and brings the old one back after a day`() = runTest {
        val repository = repository()
        repository.setChatWallpaper(ChatWallpaper.WAVES)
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
        assertEquals(ChatWallpaper.WAVES, repository.settings.value.chatWallpaper)
        assertEquals(ChatWallpaper.WAVES, repository.getSettings().chatWallpaper)
        assertEquals(0L, repository.getSettings().specialWallpapersUntil)
    }

    @Test fun `choosing a free background during the day replaces the special one`() = runTest {
        val repository = repository()
        repository.unlockSpecialWallpaper(ChatWallpaper.ORIGAMI)
        repository.setChatWallpaper(ChatWallpaper.PLAIN)
        assertEquals(ChatWallpaper.PLAIN, repository.getSettings().chatWallpaper)
        assertEquals(epoch + day, repository.getSettings().specialWallpapersUntil)
    }
}
