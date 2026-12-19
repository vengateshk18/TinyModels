package com.ai.tinymodels.feature.home

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeServerEntryTest {
    @Test
    fun homeToolbarOpensAppServerDirectly() {
        val root = File("src/main/java/com/ai/tinymodels/feature")
        val home = root.resolve("home/HomeScreen.kt").readText()
        val navigation = root.resolve("navigation/TinyModelsApp.kt").readText()
        val homeRoute = navigation.substringAfter("composable(Routes.HOME)")
            .substringBefore("composable(Routes.CHAT)")
        assertTrue("Home toolbar should offer server status", "HomeServerCapsule(onClick = onOpenServer)" in home)
        assertTrue("Home should open the App Server route", "onOpenServer = { navController.navigate(Routes.APP_SERVER)" in homeRoute)
    }
}
