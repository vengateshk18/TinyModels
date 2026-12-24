package com.ai.tinymodels.feature.settings

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatWallpaperRouteTest {
    private fun read(path: String) = File("src/main/java/com/ai/tinymodels", path).readText()

    @Test fun settingsAppearanceLinksToWallpaperDirectlyAfterThemes() {
        val settings = read("feature/settings/SettingsScreen.kt")
        val group = settings.substringAfter("private fun AppearancePreferences(")
            .substringBefore("private fun ChatInferenceSection(")
        assertTrue(Regex(
            "onClick = onAppearance\\s*\\)\\s*SettingsDivider\\(\\)\\s*SettingsNavigationItem\\("
        ).find(group)?.let { nextRow ->
            val row = group.substring(nextRow.range.last + 1).substringBefore("SettingsDivider()")
            row.contains("R.string.settings_chat_background_title") &&
                row.contains("settings.chatWallpaper.labelRes") && row.contains("onClick = onChatBackground")
        } == true)
        assertFalse(read("feature/settings/AppearanceDetailScreen.kt").contains("R.string.settings_chat_background_title"))
        val nav = read("feature/navigation/TinyModelsApp.kt")
        assertTrue(nav.substringAfter("composable(Routes.SETTINGS)").substringBefore("composable(Routes.APPEARANCE)")
            .contains("navController.navigate(Routes.CHAT_BACKGROUND)"))
        assertTrue(nav.contains("composable(Routes.CHAT_BACKGROUND)"))
        assertTrue(nav.contains("rememberUpdatedState(chatWallpaper)"))
        for (route in listOf("CHAT_ROOM", "CHAT_ROOM_WITH_PREF")) {
            val destination = nav.substringAfter("route = Routes.$route,").substringBefore("\n                composable")
            assertTrue(destination.contains("ChatRoomImageEntry(navController, roomEntry, chatWallpaper = liveChatWallpaper.value)"))
        }
    }
    @Test fun wallpaperTapUsesImmediateSaveAndDedicatedNativeAd() {
        val screen = read("feature/settings/ChatWallpaperScreen.kt")
        assertFalse(screen.contains("chat-wallpaper-apply"))
        assertTrue(screen.contains("onSelect = { onSelectWallpaper(wallpaper) }"))
        assertTrue(screen.contains("NativeAdSlot(AdPlacement.ChatBackground"))
    }

    @Test fun savingDoesNotResizeTheWallpaperPreviewOrGridRows() {
        val screen = read("feature/settings/ChatWallpaperScreen.kt")
        val preview = screen.substringAfter("item(key = \"sample\"").substringBefore("items(ChatWallpaper.entries")
        assertTrue("The sample keeps its height while saving or failing", "ConversationSample(applied)" in preview)
        assertFalse("No transient content is inserted ahead of the tiles", "if (" in preview)
        assertTrue("Save failures are shown without resizing the grid", "snackbarHost = { SnackbarHost(" in screen)
        val tile = screen.substringAfter("private fun WallpaperTile(").substringBefore("@Preview")
        assertFalse("Selection cannot change label metrics and row height", "fontWeight = if (selected)" in tile)
    }

    @Test fun settingsReservesBottomInsetsAndLeavesChatDeletionToStorage() {
        val settings = read("feature/settings/SettingsScreen.kt").substringBefore("// ---- Sections")
        assertFalse(settings.contains("clearChatHistory"))
        assertFalse(settings.contains("DataSection("))
        assertTrue(settings.contains("WindowInsetsSides.Bottom"))
        assertTrue(settings.contains("WindowInsets.tappableElement"))
        assertTrue(read("feature/storage/StorageDetails.kt").contains("All.CHATS -> R.string.settings_clear_chat_history"))
    }
}
