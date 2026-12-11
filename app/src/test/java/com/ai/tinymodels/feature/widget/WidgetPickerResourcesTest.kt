package com.ai.tinymodels.feature.widget

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class WidgetPickerResourcesTest {
    private val resources = File("src/main/res")
    private val providers = listOf("tinymodels_widget_info", "today_paper_widget_info")

    @Test
    fun `each widget provides its own scalable picker preview`() {
        val previews = providers.map { provider ->
            resourceFile(provider, "previewLayout", "@layout/", "layout", "xml")
        }
        assertEquals(providers.size, previews.distinct().size)
    }

    @Test
    fun `each widget provides its own static picker preview for older launchers`() {
        val previews = providers.map { provider ->
            resourceFile(provider, "previewImage", "@drawable/", "drawable-nodpi", "png")
        }
        assertEquals(providers.size, previews.distinct().size)
    }

    @Test
    fun `each widget loads with its own layout before live data arrives`() {
        val layouts = providers.map { provider ->
            val initial = resourceFile(provider, "initialLayout", "@layout/", "layout", "xml")
            assertNotEquals(
                "$provider should keep its picker sample out of the placed widget",
                attribute(provider, "previewLayout"),
                attribute(provider, "initialLayout")
            )
            initial
        }
        assertEquals(providers.size, layouts.distinct().size)
    }

    @Test
    fun `paper widget offers a shorter footprint without changing its two row default grid size`() {
        assertEquals("96dp", attribute("today_paper_widget_info", "minHeight"))
        assertEquals("72dp", attribute("today_paper_widget_info", "minResizeHeight"))
        assertEquals("2", attribute("today_paper_widget_info", "targetCellHeight"))
    }

    private fun resourceFile(
        provider: String,
        attribute: String,
        prefix: String,
        directory: String,
        extension: String
    ): File {
        val reference = attribute(provider, attribute)
        assertTrue("$provider needs a $attribute reference", reference.startsWith(prefix))
        val file = File(resources, "$directory/${reference.removePrefix(prefix)}.$extension")
        assertTrue("Missing resource referenced by $provider: $file", file.isFile)
        return file
    }

    private fun attribute(provider: String, attribute: String): String {
        val parser = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val info: Element = parser.newDocumentBuilder()
            .parse(File(resources, "xml/$provider.xml")).documentElement
        return info.getAttributeNS("http://schemas.android.com/apk/res/android", attribute)
    }
}
