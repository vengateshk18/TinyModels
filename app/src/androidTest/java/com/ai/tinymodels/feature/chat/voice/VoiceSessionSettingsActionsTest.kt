package com.ai.tinymodels.feature.chat.voice

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.tinymodels.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class VoiceSessionSettingsActionsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun voiceSearchSwitchUsesTheEffectiveSharedPreferenceAndHonorsTheGlobalGate() {
        val available = mutableStateOf(true)
        val optedIn = mutableStateOf(false)
        var inferenceOpened = 0
        compose.setContent {
            MaterialTheme {
                VoiceSessionSettingsContent(
                    search = voiceSearchControl(available.value, optedIn.value, busy = false),
                    searchAvailable = available.value, canConfigureInference = true,
                    onSearchChange = { optedIn.value = it }, onInference = { inferenceOpened++ },
                    onDismiss = {}
                )
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val search = compose.onNodeWithText(context.getString(R.string.chat_options_web_search))
        search.assertIsOff().performClick().assertIsOn()
        compose.runOnIdle {
            assertEquals(true, optedIn.value)
            available.value = false
        }
        search.assertIsOff().assertIsNotEnabled()
        compose.onNodeWithText(context.getString(R.string.chat_settings_title)).performClick()
        compose.runOnIdle { assertEquals(1, inferenceOpened) }
    }
}
