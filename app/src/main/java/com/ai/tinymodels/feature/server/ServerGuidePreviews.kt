package com.ai.tinymodels.feature.server

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import com.ai.tinymodels.core.ui.theme.colorSchemeFor
import com.ai.tinymodels.domain.model.AppTheme

@Composable
private fun FixtureGuide(page: GuidePage, appTheme: AppTheme = AppTheme.DEFAULT, dark: Boolean = false) {
    val assets = LocalContext.current.assets
    val guide = remember(assets) {
        ServerGuideContent.read { file -> assets.open(file).bufferedReader().use { it.readText() } }
    }
    MaterialTheme(colorScheme = colorSchemeFor(appTheme, dark)) {
        ServerGuideLayout(
            guide = guide, onBack = {}, baseUrl = "http://192.0.2.23:8000/v1",
            modelId = "example-model-id", access = ServerAccess.WIFI,
            onOpenClientSetup = {}, copy = {}, testConnection = { true }, initialPage = page,
        )
    }
}

@Preview(name = "Server guide · Setup", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun ServerGuideSetupPreview() = FixtureGuide(GuidePage.SETUP)

@Preview(name = "Server guide · API", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun ServerGuideApiPreview() = FixtureGuide(GuidePage.API)

@Preview(name = "Server guide · Help", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun ServerGuideHelpPreview() = FixtureGuide(GuidePage.HELP)

@Preview(name = "Server guide · Landscape", widthDp = 845, heightDp = 390, showBackground = true)
@Composable private fun ServerGuideLandscapePreview() = FixtureGuide(GuidePage.API, AppTheme.NIGHT_OWL, dark = true)
