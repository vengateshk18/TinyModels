package com.ai.tinymodels.feature.server

import androidx.compose.material3.lightColorScheme
import com.ai.tinymodels.core.ui.theme.colorSchemeFor
import com.ai.tinymodels.domain.model.AppTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerThemeTest {
    @Test fun serverScreensDoNotOverrideAppearanceWithFixedColors() {
        val feature = File("src/main/java/com/ai/tinymodels/feature")
        val files = feature.resolve("server").listFiles().orEmpty().filter { it.extension == "kt" } +
            feature.resolve("home/HomeServerCapsule.kt")
        val fixedColor = Regex("""\bColor\s*\(\s*(?:0x|[0-9])|\bColor\.(?:White|Black|Red|Green|Blue|Gray|DarkGray|LightGray|Cyan|Magenta|Yellow)\b""")
        val overrides = files.sortedBy { it.name }.flatMap { source ->
            source.readLines().mapIndexedNotNull { index, line ->
                if (fixedColor.containsMatchIn(line)) "${source.name}:${index + 1}" else null
            }
        }

        assertEquals("Server colors should come from the active Material color scheme", emptyList<String>(), overrides)
    }

    @Test fun everyAppearancePaletteProvidesPairedStateAndActionColorsInLightAndDark() {
        for (appTheme in AppTheme.entries) {
            for (dark in listOf(false, true)) {
                val scheme = colorSchemeFor(appTheme, dark)
                val detail = serverDetailColors(scheme)
                val guide = serverGuideColors(scheme)
                assertEquals(scheme.surface, detail.page)
                assertEquals(scheme.surface, guide.background)
                assertEquals(scheme.surfaceContainerLow, detail.card)
                assertEquals(detail.card, guide.card)
                assertEquals(detail.action, guide.action)
                assertEquals(ServerColorPair(scheme.primaryContainer, scheme.onPrimaryContainer), detail.hero(ServerHeroPhase.READY))
                assertEquals(detail.hero(ServerHeroPhase.READY), guide.selected)
                assertEquals(ServerColorPair(scheme.secondaryContainer, scheme.onSecondaryContainer), detail.hero(ServerHeroPhase.LIVE))
                assertEquals(detail.hero(ServerHeroPhase.LIVE), guide.live)
                assertEquals(ServerColorPair(scheme.errorContainer, scheme.onErrorContainer), detail.hero(ServerHeroPhase.START_ERROR))
                for (pair in listOf(detail.action, detail.selected, detail.live, detail.failure)) {
                    assertTrue("$appTheme dark=$dark has low contrast: $pair",
                        serverContrast(pair.content, pair.container) >= 4.5f)
                }
            }
        }
    }

    @Test fun aWallpaperSchemeIsUsedDirectlyAndCanSupplyAnAccessibleActionFallback() {
        val scheme = lightColorScheme(primary = androidx.compose.ui.graphics.Color.White,
            onPrimary = androidx.compose.ui.graphics.Color.White)
        val action = ServerColorPair(scheme.primaryContainer, scheme.onPrimaryContainer)
        assertEquals(action, serverDetailColors(scheme).action)
        assertEquals(action, serverGuideColors(scheme).action)
    }
}
