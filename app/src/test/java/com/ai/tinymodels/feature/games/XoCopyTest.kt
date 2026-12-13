package com.ai.tinymodels.feature.games

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test

class XoCopyTest {
    @Test fun setupDisplaysTheWholeMarkSelectionLabel() {
        val strings = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/values/strings_games.xml")).getElementsByTagName("string")
        val label = (0 until strings.length).map(strings::item)
            .single { it.attributes.getNamedItem("name").nodeValue == "xo_choose_side" }
        assertEquals("Choose your mark", label.textContent)
    }
}
