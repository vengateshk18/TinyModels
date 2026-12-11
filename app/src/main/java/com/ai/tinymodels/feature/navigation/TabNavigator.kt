package com.ai.tinymodels.feature.navigation

/**
 * Decision logic for bottom-navigation taps, kept pure so the navigation
 * behavior can be unit tested.
 *
 * Bug being guarded: tapping the tab you are already on re-created the
 * destination (popUpTo popped the current entry before launchSingleTop could
 * dedupe it), so every repeat tap rebuilt the screen. The decision is made
 * here: a tap on the active tab never reaches the NavController.
 */
object TabNavigator {

    /**
     * True when the NavController should switch to [targetRoute].
     *
     * @param currentRoute route of the destination currently shown, or null
     * before the graph is resolved.
     */
    fun shouldNavigate(currentRoute: String?, targetRoute: String): Boolean =
        currentRoute != targetRoute

    /** Bottom-bar destinations in display order. Settings opens from the gear in each tab's top bar. */
    val tabs: List<String> = listOf(Routes.HOME, Routes.CHAT, Routes.MODELS, Routes.GAMES, Routes.DISCOVER)

    fun showsBottomBar(route: String?): Boolean = route in tabs
}

/** The settings gear turns half a turn on every tap, continuing from where it stopped. */
object SettingsGear {
    fun nextRotation(current: Float): Float = current + 180f
}
