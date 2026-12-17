package com.ai.tinymodels.core.ui.feed

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test

/** The hand-made Lottie files must be valid, loop cleanly and stay small. */
class FeedAnimationsTest {
    @Test fun everyFeedAnimationIsAWellFormedLoop() {
        for (name in listOf("feed_searching.json", "feed_empty.json")) {
            val file = File("src/main/res/raw", name)
            assertTrue("$name exists", file.isFile)
            assertTrue("$name stays small", file.length() < 24_000)
            val json = JSONObject(file.readText())
            val frames = json.getDouble("op") - json.getDouble("ip")
            assertTrue(name, json.getDouble("fr") in 24.0..60.0 && frames > 0)
            assertTrue(name, json.getInt("w") > 0 && json.getInt("h") > 0)
            val layers = json.getJSONArray("layers")
            assertTrue(name, layers.length() > 0)
            for (index in 0 until layers.length()) {
                val layer = layers.getJSONObject(index)
                assertTrue(name, layer.getDouble("op") >= json.getDouble("op"))
            }
        }
    }
}
