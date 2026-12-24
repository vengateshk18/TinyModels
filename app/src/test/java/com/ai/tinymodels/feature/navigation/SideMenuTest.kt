package com.ai.tinymodels.feature.navigation

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class SideMenuTest {
    private val app = File("src/main/java/com/ai/tinymodels/feature/navigation/TinyModelsApp.kt").readText()

    @Test
    fun `wide screens show the same tabs beside the content instead of below it`() {
        assertTrue("if (showBottomBar && !sideMenu)" in app)
        assertTrue("if (showBottomBar && sideMenu)" in app)
        assertTrue("One list feeds both menus", app.split("bottomNavItems.forEach").size == 3)
    }

    @Test
    fun `the side menu keeps clear of the camera and the gesture bar`() {
        val rail = app.substringAfter("val besideMenu").substringBefore("NavHost(")
        assertTrue("The content must not leave the same room twice", rail.split("windowInsetsPadding(besideMenu)").size == 2 && "NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer, windowInsets" in rail)
        assertTrue("Without the bottom bar somebody has to respect the gesture bar", "navigationBars" in rail)
        assertTrue("A low screen can scroll to the last tab", "verticalScroll" in rail)
    }
}
