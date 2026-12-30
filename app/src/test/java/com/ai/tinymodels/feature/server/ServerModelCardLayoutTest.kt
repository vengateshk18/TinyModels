package com.ai.tinymodels.feature.server

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerModelCardLayoutTest {
    @Test fun modelDetailsPrecedeTheChangeAction() {
        val card = File("src/main/java/com/ai/tinymodels/feature/server/ServerCards.kt").readText()
            .substringAfter("fun ModelCard(")
            .substringBefore("fun variantLabel(")
        val details = card.indexOf("variantLabel(model)")
        val change = card.indexOf("""testTag("server-model")""")
        assertTrue("The name and variant are read before the Change action", details >= 0 && change > details)
    }
}
