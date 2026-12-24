package com.ai.tinymodels.feature.imagegen

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ImageReportEmailFallbackTest {
    private val src = listOf(File("src/main/java/com/ai/tinymodels"), File("app/src/main/java/com/ai/tinymodels"))
        .first { it.isDirectory }

    @Test fun settingsAndImageReportsUseTheSameCorrectSupportComposer() {
        val settings = src.resolve("feature/settings/SettingsScreen.kt").readText()
        val report = src.resolve("feature/imagegen/ImageReportButton.kt").readText()
        val constants = src.resolve("core/common/TinyConstants.kt").readText()
        assertTrue("The published support mailbox must be correct", constants.contains("vengatesh00014@gmail.com"))
        assertFalse(settings.contains("gamil.com"))
        assertTrue(settings.contains("openSupportEmail("))
        assertTrue(report.contains("openSupportEmail("))
    }

    @Test fun supportComposerNeverAttachesOrSendsPrivateContent() {
        val helper = src.resolve("core/common/SupportEmail.kt")
        assertTrue("Missing email-only composer", helper.isFile)
        val source = helper.readText()
        assertTrue(source.contains("Intent.ACTION_SENDTO"))
        assertTrue(source.contains("TinyConstants.SUPPORT_EMAIL_ADDRESS"))
        assertTrue(source.contains("Intent.EXTRA_SUBJECT"))
        assertFalse(source.contains("Intent.EXTRA_TEXT"))
        assertFalse(source.contains("Intent.EXTRA_STREAM"))
        assertFalse(source.contains("FLAG_GRANT_READ_URI_PERMISSION"))
    }
    @Test fun unconfiguredReportOpensTheComposerInsteadOfShowingASetupWarning() {
        val source = src.resolve("feature/imagegen/ImageReportButton.kt").readText()
        assertFalse(source.contains("R.string.image_report_unavailable"))
        assertTrue("The Report click must call the composer without an intermediate dialog",
            Regex("""if\s*\(emailOnly\)\s*\{\s*composeEmail\(\)""")
                .containsMatchIn(source))
    }
}
