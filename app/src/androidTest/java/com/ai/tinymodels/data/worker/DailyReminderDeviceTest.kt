package com.ai.tinymodels.data.worker

import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.ai.tinymodels.domain.daily.DailyGame
import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.feature.daily.DailyPictures
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the real workers now instead of at their time. What they post stays in the shade to look at. */
@RunWith(AndroidJUnit4::class)
class DailyReminderDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** Covers are decoded straight into graphics memory, which an ordinary canvas cannot read. */
    @Test fun aCoverFromGraphicsMemoryCanBeDrawn() {
        val plain = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        val picture = DailyPictures.papers(AppSettings(), checkNotNull(plain.copy(Bitmap.Config.HARDWARE, false)))
        assertEquals(Color.GREEN, picture.getPixel(216, 204))
    }

    @Test fun everyWorkerRunsAndPostsAtMostOneNotificationEach() = runBlocking {
        val work = WorkManager.getInstance(context)
        val requests = DailyGame.entries.map { OneTimeWorkRequestBuilder<DailyChallengeWorker>().setInputData(workDataOf("game" to it.key)).build() } +
            OneTimeWorkRequestBuilder<DiscoverDigestWorker>().build()
        requests.forEach { request ->
            work.enqueue(request)
            val state = withTimeout(TimeUnit.SECONDS.toMillis(60)) { work.getWorkInfoByIdFlow(request.id).first { it != null && it.state.isFinished }!!.state }
            assertEquals(WorkInfo.State.SUCCEEDED, state)
        }
        val shown = context.getSystemService(NotificationManager::class.java).activeNotifications.map { it.tag }
        assertEquals(shown.distinct(), shown)
    }
}
