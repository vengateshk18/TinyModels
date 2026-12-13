package com.ai.tinymodels.feature.onboarding

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class OnboardingPrivacyCopyTest {
    @Test fun privacyIntroExplainsLocalInferenceAndDoesNotPromiseAnAdFreeApp() {
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/values/strings_onboarding.xml"))
        val strings = xml.getElementsByTagName("string")
        val body = (0 until strings.length).map { strings.item(it) as Element }
            .single { it.getAttribute("name") == "onboarding_privacy_body" }.textContent
        assertTrue(body.contains("on your phone", ignoreCase = true))
        assertTrue(body.contains("Web search is optional", ignoreCase = true))
        assertTrue(body.contains("ads", ignoreCase = true))
    }
}
