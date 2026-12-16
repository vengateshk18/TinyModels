package com.ai.tinymodels.feature.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.model.ChatWallpaper
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ChatWallpaperScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun tapSavesImmediatelyAndFailureKeepsThePreviousWallpaper() {
        val applied = mutableStateOf(ChatWallpaper.PLAIN)
        val state = mutableStateOf(ChatWallpaperSaveState.Idle)
        val writes = mutableListOf<ChatWallpaper>()
        compose.setContent {
            MaterialTheme {
                ChatWallpaperContent(
                    applied = applied.value,
                    saveState = state.value,
                    onSelectWallpaper = {
                        writes += it
                        state.value = ChatWallpaperSaveState.Saving
                    },
                    onClearFailure = { state.value = ChatWallpaperSaveState.Idle },
                    onBack = {}
                )
            }
        }
        with(compose) {
            val grid = onNode(hasScrollToIndexAction())
            val back = onNodeWithContentDescription(context.getString(R.string.common_back))
            val orbits = onNode(isSelectable() and hasText(context.getString(R.string.settings_chat_background_orbits)))
            onNodeWithTag("chat-wallpaper-apply").assertDoesNotExist()
            grid.performScrollToKey("sample")
            val beforeSave = orbits.getUnclippedBoundsInRoot()
            orbits.performClick().assertIsNotEnabled()
            assertEquals(beforeSave, orbits.getUnclippedBoundsInRoot())
            back.assertIsNotEnabled()
            runOnIdle {
                assertEquals(listOf(ChatWallpaper.ORBITS), writes)
                state.value = ChatWallpaperSaveState.Failed
            }

            assertEquals(beforeSave, orbits.getUnclippedBoundsInRoot())
            onNodeWithText(context.getString(R.string.settings_chat_background_save_error)).assertExists()
            back.assertIsEnabled()
            grid.performScrollToKey(ChatWallpaper.PLAIN.id)
            onNode(isSelectable() and hasText(context.getString(R.string.settings_chat_background_plain)))
                .assertIsSelected()
            grid.performScrollToKey(ChatWallpaper.ORBITS.id)
            val beforeRetry = orbits.getUnclippedBoundsInRoot()
            orbits.performClick()
            runOnIdle {
                assertEquals(listOf(ChatWallpaper.ORBITS, ChatWallpaper.ORBITS), writes)
                applied.value = ChatWallpaper.ORBITS
                state.value = ChatWallpaperSaveState.Idle
            }
            orbits.assertIsSelected()
            assertEquals(beforeRetry, orbits.getUnclippedBoundsInRoot())
            back.assertIsEnabled()
        }
    }

    @Test
    fun restorationShowsSavedSelectionWithoutWritingAgain() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            MaterialTheme {
                ChatWallpaperContent(
                    applied = ChatWallpaper.ORBITS,
                    saveState = ChatWallpaperSaveState.Idle,
                    onSelectWallpaper = { error("Restoring the screen must not write a preference") },
                    onClearFailure = {},
                    onBack = {}
                )
            }
        }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNode(hasScrollToIndexAction()).performScrollToKey(ChatWallpaper.ORBITS.id)
        compose.onNode(isSelectable() and hasText(context.getString(R.string.settings_chat_background_orbits)))
            .assertIsSelected()
    }
}
