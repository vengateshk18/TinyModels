package com.ai.tinymodels.feature.settings

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class LauncherIconArtworkTest {
    private val styles = listOf("midnight", "porcelain", "starlight", "christmas")

    @Test fun allAlternatesKeepTheClassicRobotGeometry() {
        val robot = setOf("ears", "shell", "bezel", "face", "eyes", "top", "middle", "base", "network", "nodes")
            .map { "@string/launcher_robot_$it" }.toSet()
        for (name in styles) {
            val paths = layerPaths(name, "foreground")
            assertEquals("$name must retain the robot, three model layers and network mark",
                robot, paths.intersect(robot))
        }
    }

    @Test fun monochromeIconsRetainTheFaceAndModelStack() {
        for (name in styles) {
            val paths = layerPaths(name, "monochrome")
            for (part in listOf("eyes", "top", "middle", "base")) {
                assertTrue("$name is missing the robot's $part", "@string/launcher_robot_$part" in paths)
            }
        }
    }

    private fun layerPaths(name: String, layer: String): Set<String> {
        val icon = parse("mipmap-anydpi-v26/ic_launcher_$name")
        val drawable = (icon.getElementsByTagName(layer).item(0) as Element)
            .getAttribute("android:drawable").removePrefix("@")
        val paths = parse(drawable).getElementsByTagName("path")
        return (0 until paths.length).map { (paths.item(it) as Element).getAttribute("android:pathData") }.toSet()
    }

    private fun parse(resource: String): Element = DocumentBuilderFactory.newInstance()
        .newDocumentBuilder().parse(File("src/main/res/$resource.xml")).documentElement
}
