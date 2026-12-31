package com.ai.tinymodels.core.ads

import com.ai.tinymodels.BuildConfig
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

class AdConfigurationTest {
    @Test
    fun `debug installs alongside the release package`() {
        val expected = if (BuildConfig.DEBUG) "com.ai.tinymodels.debug" else "com.ai.tinymodels"
        assertEquals(expected, BuildConfig.APPLICATION_ID)
    }

    @Test
    fun `every ad placement uses the shared ads switch before consent`() {
        val source = File("src/main/java/com/ai/tinymodels/core/ads/AdConsent.kt").readText()
        val gate = source.substringAfter("fun rememberAllowedAdGate").substringBefore("fun rememberAdPrivacyOptions")
        org.junit.Assert.assertTrue(gate.indexOf("if (!rememberAdsEnabled()) return null") in 0 until gate.indexOf("activity.consentSession()"))
    }

    @Test
    fun `ad units match the build variant and format`() {
        val units = mapOf(
            "AD_APPEARANCE" to "9080765042",
            "AD_FONT" to "5011005590",
            "AD_CHAT_BACKGROUND" to "1356890528",
            "AD_CHAT_THINKING_DISPLAY" to "7586032194",
            "AD_CHAT_WEB_SEARCH" to "8871193707",
            "AD_CHAT_MODEL_PERFORMANCE" to "4556544174",
            "AD_COLLECTION_DETAIL" to "1473191626",
            "AD_COLLECTIONS_LIST" to "7383201261",
            "AD_IMAGE_GEN_ANIMATION" to "2941393377",
            "AD_IMAGE_GALLERY_PREVIEW" to "2727283724",
            "AD_IMAGE_GALLERY" to "3180553176",
            "AD_IMAGE_MODEL_LIST" to "4423508778",
            "AD_IMAGE_PROMPT" to "9745961525",
            "AD_IMAGE_RESULT" to "1605773746",
            "AD_SERVER_DETAIL" to "1222630368",
            "AD_MODEL_DETAIL" to "2344641350",
            "AD_DOWNLOADED_MODEL" to "8718478017",
            "AD_GAME_SETUP" to "2347289592",
            "AD_PAPER_1" to "3713563347",
            "AD_PAPER_2" to "1570936537",
            "AD_BLOG_1" to "1769926283",
            "AD_BLOG_2" to "4835073328",
            "AD_CHAT_BANNER" to "6631691521",
            "AD_GAME_END" to "9895828317",
            "AD_SERVER_START" to "6881656316",
            "AD_GAME_HINT" to "7269664974",
            "AD_BENCHMARK_INFO" to "5309484534",
            "AD_BENCHMARK_RESULT" to "4141687180",
            "AD_BENCHMARK_RUNNING" to "6594646048",
            "AD_BLOGS_LIST" to "9799393886",
            "AD_DEVICE_INFO" to "2309730763",
            "AD_DOWNLOADED_MODELS_LIST" to "1266618540",
            "AD_HOME" to "6239422822",
            "AD_MODELS_LIST" to "1015016301",
            "AD_PAPERS_LIST" to "1206587998",
            "AD_STORAGE" to "6598836279",
            "AD_DOWNLOADED_IMAGE_MODEL" to "4970303680",
            "AD_IMAGE_MODEL_DETAIL" to "6651415975",
            "AD_TOOLS" to "6621973309",
            "AD_CHAT_LIST" to "1761131508",
            "AD_GAMES_LIST" to "2359897304",
            "AD_SERVER_GUIDE" to "3993552331",
            "AD_IMAGE_BENCHMARK" to "3475190936",
            "AD_BENCHMARK_EXIT" to "9116877341",
            "AD_IMAGE_EXIT" to "7803795673",
            "AD_BEST_MOVE" to "8535945924",
            "AD_CHAT_BACKGROUND_REWARD" to "6428143989",
            "AD_TINY" to "9607023434",
            "AD_LANGUAGE" to "2037177681",
            "AD_DOCUMENTS" to "4124284972",
            "AD_DEV_NOTES" to "1146079484",
            "AD_GAME_ACTIVITY" to "8027870960",
            "AD_MANAGE_MODELS" to "7101802101",
            "AD_ESSENTIAL_MODEL" to "3987865248",
            "AD_READING_EXIT" to "4088625955",
            "AD_DAILY_EXIT" to "3932024922",
            "AD_TINY_REWARD" to "9048620236"
        )
        val fields = BuildConfig::class.java.fields.filter { it.name.startsWith("AD_") }
        assertEquals(units.keys, fields.map { it.name }.toSet())
        for (field in fields) {
            val sample = when (field.name) {
                "AD_CHAT_BANNER" -> "9214589741"
                "AD_GAME_END", "AD_SERVER_START", "AD_BENCHMARK_EXIT", "AD_IMAGE_EXIT", "AD_READING_EXIT", "AD_DAILY_EXIT" -> "1033173712"
                "AD_GAME_HINT", "AD_BEST_MOVE", "AD_CHAT_BACKGROUND_REWARD", "AD_TINY_REWARD" -> "5224354917"
                else -> "2247696110"
            }
            val expected = if (BuildConfig.DEBUG) "ca-app-pub-3940256099942544/$sample"
                else "ca-app-pub-1239652378853704/${units.getValue(field.name)}"
            assertEquals(field.name, expected, field.get(null))
        }
    }

    @Test
    fun `manifest identifies the TinyModels AdMob app for release`() {
        assertEquals("ca-app-pub-1239652378853704~9226271137", manifestAdApp("main"))
    }

    @Test
    fun `debug manifest uses Google's sample app to avoid the live consent configuration`() {
        assertEquals("ca-app-pub-3940256099942544~3347511713", manifestAdApp("debug"))
    }

    private fun manifestAdApp(sourceSet: String): String? {
        val file = File("src/$sourceSet/AndroidManifest.xml")
        if (!file.isFile) return null
        val namespace = "http://schemas.android.com/apk/res/android"
        val records = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(file)
            .getElementsByTagName("meta-data")
        val adApp = (0 until records.length).map { records.item(it) as Element }
            .singleOrNull { it.getAttributeNS(namespace, "name") == "com.google.android.gms.ads.APPLICATION_ID" }
        return adApp?.getAttributeNS(namespace, "value")
    }
}
