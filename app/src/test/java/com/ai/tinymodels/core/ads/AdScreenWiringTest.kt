package com.ai.tinymodels.core.ads

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression checks for placements, which must not depend on an ad actually filling. */
class AdScreenWiringTest {
    @Test fun `chat room does not mount a banner`() {
        val chat = source("feature/chat/ChatRoomScreen.kt")
        assertFalse("The chat banner is disabled for now", Regex("""\bChatBanner\s*\(""").containsMatchIn(chat))
    }

    @Test fun `downloaded model ad follows the last action`() {
        val content = source("feature/models/screens/DownloadedFileDetailScreen.kt")
            .substringAfter("private fun FileDetailContent")
            .substringBefore("private fun InfoRow")
        val ad = content.indexOf("AdPlacement.DownloadedModel")
        val delete = content.indexOf("R.string.downloaded_file_delete)")
        assertTrue("Delete must exist and be above the ad", delete >= 0 && ad > delete)
    }

    private fun source(path: String): String =
        File("src/main/java/com/ai/tinymodels", path).readText()
}
