package com.ai.tinymodels.feature.home

/** One-tap actions offered on the Home dashboard. */
enum class HomeQuickAction {
    NEW_CHAT,
    VOICE_MODE,
    WEB_SEARCH
}

object HomeQuickActions {

    /** The three dashboard shortcuts, including the Web search settings entry when disabled. */
    fun grid(hasModel: Boolean, webSearchEnabled: Boolean): List<HomeQuickActionTile> =
        listOf(
            HomeQuickActionTile(HomeQuickAction.NEW_CHAT, enabled = hasModel),
            HomeQuickActionTile(HomeQuickAction.VOICE_MODE, enabled = hasModel),
            HomeQuickActionTile(
                HomeQuickAction.WEB_SEARCH,
                enabled = hasModel && webSearchEnabled
            )
        )
}

data class HomeQuickActionTile(val action: HomeQuickAction, val enabled: Boolean)
