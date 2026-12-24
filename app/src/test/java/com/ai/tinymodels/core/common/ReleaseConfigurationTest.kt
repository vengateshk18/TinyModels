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

    @Test fun publishedStudioBuildRequiresACompleteFirestoreConfiguration() {
        val source = app.readText()
        val ci = workflow.readText()
        assertTrue(source.contains("IMAGE_STUDIO_RELEASE"))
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

    @Test fun releasesIncludeImageStudioAndHuggingFaceImageSearch() {
        val source = app.readText()
        val switch = source.substringAfter("val imageStudioRelease =").substringBefore("toBooleanStrict()")
        assertTrue(switch.contains(".orElse(\"true\")"))
        assertFalse(switch.contains("\"false\""))
        assertTrue(source.contains("""buildConfigField("boolean", "IMAGE_HUB_BROWSE", imageStudioRelease.toString())"""))
        assertTrue(workflow.readText().contains("IMAGE_STUDIO_RELEASE: \${{ vars.IMAGE_STUDIO_RELEASE || 'true' }}"))
    }

    /** Debug builds and CI have no Firebase values, and must still build. */
    @Test fun missingReportSettingsStopOnlyReleaseBuilds() {
        val source = app.readText()
        assertTrue(source.contains("""if (name == "preReleaseBuild") dependsOn(checkImageReportSettings)"""))
        assertFalse(source.contains("if (imageStudioRelease) {\n    require("))
    }

    /** Its native code finds these classes by name, and the library ships no shrinker rules of its own. */
    @Test fun theShrinkerKeepsTheImageSafetyLibrary() {
        val rules = File(app.absoluteFile.parentFile, "proguard-rules.pro").readLines()
        assertTrue(rules.contains("-keep class ai.onnxruntime.** { *; }"))
    }
}
