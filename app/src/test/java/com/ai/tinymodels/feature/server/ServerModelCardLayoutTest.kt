package com.ai.tinymodels.feature.server

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerModelCardLayoutTest {
    @Test fun modelDetailsPrecedeTheChangeAction() {
        val card = File("src/main/java/com/ai/tinymodels/feature/server/AppServerScreen.kt").readText()
            .substringAfter("private fun ModelCard(")
            .substringBefore("private fun variantLabel(")
        val details = card.indexOf("variantLabel(model)")
        val change = card.indexOf("""testTag("server-model")""")
        assertTrue("The Change action belongs below the model name and variant", details >= 0 && change > details)
    }
}
