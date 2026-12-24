package com.ai.tinymodels.feature.settings

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

class LauncherIconManifestTest {
    private val application = parse(File("src/main/AndroidManifest.xml"))
        .children("application").single()

    @Test fun onlyTheExistingMainActivityCanLaunchByDefault() {
        val launchers = (application.children("activity") + application.children("activity-alias"))
            .filter { component ->
                component.children("intent-filter").any { filter ->
                    filter.children("action").any { it.android("name") == "android.intent.action.MAIN" } &&
                        filter.children("category").any { it.android("name") == "android.intent.category.LAUNCHER" }
                }
            }

        assertEquals(listOf(".MainActivity"), launchers.filter { it.android("enabled") != "false" }
            .map { it.android("name") })
        assertEquals(
            mapOf(
                ".LauncherMidnight" to "@mipmap/ic_launcher_midnight",
                ".LauncherPorcelain" to "@mipmap/ic_launcher_porcelain",
                ".LauncherStarlight" to "@mipmap/ic_launcher_starlight",
                ".LauncherChristmas" to "@mipmap/ic_launcher_christmas",
            ),
            launchers.filter { it.android("name") != ".MainActivity" }
                .associate { it.android("name") to it.android("icon") },
        )
        assertEquals(setOf(".MainActivity"), launchers.filter { it.tagName == "activity-alias" }
            .map { it.android("targetActivity") }.toSet())
        assertEquals(setOf("true"), launchers.map { it.android("exported") }.toSet())
    }

    @Test fun notificationAndWidgetEntryIsPrivateAndIndependentOfTheLauncher() {
        val entry = application.children("activity-alias")
            .singleOrNull { it.android("name") == ".AppEntry" }

        assertEquals(
            listOf(".MainActivity", "false", "true", emptyList<Element>()),
            entry?.let {
                listOf(it.android("targetActivity"), it.android("exported"), it.android("enabled"), it.children("intent-filter"))
            },
        )
    }

    @Test fun plainIconBackgroundsAreFullBleedWithoutAnInnerBadge() {
        for (name in listOf("midnight", "porcelain")) {
            val icon = parse(File("src/main/res/mipmap-anydpi-v26/ic_launcher_$name.xml"))
            val background = icon.children("background").single().android("drawable").removePrefix("@")
            val vector = parse(File("src/main/res/$background.xml"))
            val paths = vector.getElementsByTagName("path")
            assertEquals("$name should have a single uninterrupted background", 1, paths.length)
            assertEquals("M0,0H108V108H0Z", (paths.item(0) as Element).android("pathData"))
        }
    }

    @Test fun everyAlternateHasColorAndThemedArtwork() {
        for (name in listOf("midnight", "porcelain", "starlight", "christmas")) {
            val file = File("src/main/res/mipmap-anydpi-v26/ic_launcher_$name.xml")
            val icon = parse(file)
            assertEquals("adaptive-icon", icon.tagName)
            for (layer in listOf("background", "foreground", "monochrome")) {
                val ref = icon.children(layer).single().android("drawable").removePrefix("@")
                assertEquals("$name $layer resolves to a drawable", true,
                    File("src/main/res/$ref.xml").exists())
            }
        }
    }

    private fun parse(file: File): Element = DocumentBuilderFactory.newInstance()
        .apply { isNamespaceAware = true }
        .newDocumentBuilder().parse(file).documentElement

    private fun Element.children(tag: String): List<Element> = (0 until childNodes.length)
        .mapNotNull { childNodes.item(it) as? Element }.filter { it.tagName == tag }

    private fun Element.android(name: String): String =
        getAttributeNS("http://schemas.android.com/apk/res/android", name)
}
