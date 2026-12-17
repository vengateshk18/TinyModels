package com.ai.tinymodels.feature.chat.wallpaper

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CustomChatWallpaperDecodeTest {
    @Test fun largeReplacementIsSampledAndUnreadableFilesReturnNull() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File.createTempFile("wallpaper-", ".png", context.cacheDir)
        try {
            val large = Bitmap.createBitmap(2048, 1152, Bitmap.Config.ARGB_8888)
            try {
                file.outputStream().use { check(large.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                large.recycle()
            }
            val decoded = requireNotNull(decodeCustomChatWallpaper(file.path))
            try {
                assertEquals(1024, decoded.width)
                assertEquals(576, decoded.height)
            } finally {
                decoded.recycle()
            }
            file.writeText("unreadable")
            assertNull(decodeCustomChatWallpaper(file.path))
        } finally {
            file.delete()
        }
    }
}
