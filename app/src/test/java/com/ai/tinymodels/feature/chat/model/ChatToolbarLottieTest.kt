package com.ai.tinymodels.feature.chat.model

import android.content.res.Resources
import android.util.DisplayMetrics
import com.airbnb.lottie.LottieCompositionFactory
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatToolbarLottieTest {
    @Test fun bothToolbarAssetsParseInLottieWithThreeLayersAndAShortDuration() {
        // The JVM Android stub has no system resources; supply only the density.
        mockkStatic(Resources::class)
        try {
            val resources = mockk<Resources>()
            every { Resources.getSystem() } returns resources
            every { resources.displayMetrics } returns DisplayMetrics().apply { density = 1f }
            for (name in listOf("context", "inference")) {
                val file = File("src/main/res/raw/chat_toolbar_$name.json")
                val result = file.inputStream().use {
                    LottieCompositionFactory.fromJsonInputStreamSync(it, null)
                }
                val composition = result.value
                    ?: throw AssertionError("Invalid Lottie asset: $name", result.exception)
                assertEquals(3, composition.layers.size)
                assertTrue(composition.duration in 330f..450f)
            }
        } finally {
            unmockkStatic(Resources::class)
        }
    }
}
