package com.ai.tinymodels.core.imagegen

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalImageSafetyTest {
    @Test fun rasterLoadsTheBundledModelAndIsScreenedWithoutNetwork() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val png = File.createTempFile("image-safety-smoke", ".png", context.cacheDir)
        try {
            val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(Color.rgb(128, 128, 128))
                png.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 0, it)) }
            } finally {
                bitmap.recycle()
            }
            assertEquals(ImageSafetyVerdict.ALLOW, LocalImageSafety.classify(context, png))
        } finally {
            png.delete()
        }
    }
}
