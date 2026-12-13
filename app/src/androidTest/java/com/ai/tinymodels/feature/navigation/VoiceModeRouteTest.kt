package com.ai.tinymodels.feature.navigation

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test

class VoiceModeRouteTest {
    @get:Rule val compose = createComposeRule()

    class SessionProbe : ViewModel()

    @Test fun enteringAndLeavingVoiceRetainsTheChatRoomViewModelStore() {
        lateinit var room: SessionProbe
        var voice: SessionProbe? = null
        compose.setContent {
            val nav = rememberNavController()
            NavHost(navController = nav, startDestination = Routes.CHAT_ROOM) {
                composable(
                    Routes.CHAT_ROOM,
                    arguments = listOf(navArgument("chatId") { defaultValue = "new" })
                ) { entry ->
                    val probe: SessionProbe = viewModel(entry)
                    SideEffect { room = probe }
                    TextButton(onClick = { nav.navigate(Routes.VOICE_MODE_IN_CHAT) }) { Text("Start voice") }
                }
                composable(Routes.VOICE_MODE_IN_CHAT) { entry ->
                    val owner = remember(entry) {
                        requireNotNull(nav.previousBackStackEntry?.takeIf {
                            Routes.isVoiceRoomOwner(it.destination.route)
                        })
                    }
                    val probe: SessionProbe = viewModel(owner)
                    SideEffect { voice = probe }
                    TextButton(onClick = { nav.popBackStack() }) { Text("Return to chat") }
                }
            }
        }
        val original = compose.runOnIdle { room }
        repeat(2) {
            compose.onNodeWithText("Start voice").performClick()
            compose.runOnIdle { assertSame(original, voice) }
            compose.onNodeWithText("Return to chat").performClick()
            compose.runOnIdle { assertSame(original, room) }
        }
    }
}
