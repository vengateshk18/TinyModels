package com.ai.tinymodels.core.common

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ReleaseConfigurationTest {
    private val app = File("build.gradle.kts").takeIf { File("../.github/workflows/release.yml").isFile } ?: File("app/build.gradle.kts")
    private val workflow = listOf(File("../.github/workflows/release.yml"), File(".github/workflows/release.yml")).first { it.isFile }

    @Test fun playVersionCodeIsAnExplicitCounterInOnePlace() {
        val source = app.readText()
        val matched = Regex("""(?m)^\s*versionCode\s*=\s*([0-9_]+)\s*$""").find(source)
        assertNotNull("The checked-in Android versionCode must be an explicit integer", matched)
        assertTrue(matched!!.groupValues[1].replace("_", "").toInt() > 1_002_000)
        assertFalse(workflow.readText().contains("-PversionCode"))
    }

    @Test fun publishedStudioBuildRequiresOptInAndACompleteFirestoreConfiguration() {
        val source = app.readText()
        val ci = workflow.readText()
        assertTrue(source.contains("IMAGE_STUDIO_RELEASE"))
        assertTrue(source.contains(".orElse(\"false\")"))
        assertTrue(source.contains("src/imageStudio/licenseAssets"))
        assertFalse(source.contains("IMAGE_REPORT_URL"))
        assertFalse(ci.contains("IMAGE_REPORT_URL"))
        listOf("PROJECT_ID", "APP_ID", "API_KEY").forEach { field ->
            assertTrue(source.contains("IMAGE_REPORT_FIREBASE_" + field))
            assertTrue(ci.contains("IMAGE_REPORT_FIREBASE_" + field))
        }
        assertTrue(source.contains("src/imageReportsFirestore"))
        assertTrue(source.contains("firebase-appcheck-playintegrity"))
        assertFalse(source.contains("appcheck-debug"))
        assertFalse(ci.contains("fetch-image-studio-safety.sh"))
    }
}
