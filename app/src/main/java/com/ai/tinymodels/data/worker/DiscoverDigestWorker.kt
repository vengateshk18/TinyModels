package com.ai.tinymodels.data.worker

import kotlinx.coroutines.withTimeoutOrNull
import com.ai.tinymodels.feature.daily.DailyPictures
import com.ai.tinymodels.data.discover.DiscoverRepository
import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ai.tinymodels.core.common.DiscoverDigestNotifier
import com.ai.tinymodels.data.daily.DailyWork
import com.ai.tinymodels.data.discover.DiscoverDigestHistory
import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.discover.DiscoverSource
import com.ai.tinymodels.data.discover.PaperEdition
import com.ai.tinymodels.data.discover.gatherDigestPapers
import com.ai.tinymodels.data.discover.loadDiscoverDigest
import com.ai.tinymodels.domain.repository.SettingsRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext

@HiltWorker
internal class DiscoverDigestWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val source: DiscoverSource,
    private val settings: SettingsRepository,
    private val history: DiscoverDigestHistory,
    private val repository: DiscoverRepository
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        try {
            deliverDigest()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (runAttemptCount < 2) return Result.retry()
        }
        settings.getSettings().let { if (it.discoverDigestEnabled) work.schedule(applicationContext, it.digestTime.time) }
        return Result.success()
    }

    private suspend fun deliverDigest() {
        val today = LocalDate.now(ZoneOffset.UTC)
        val preferences = settings.getSettings()
        if (!preferences.discoverDigestEnabled || !DiscoverDigestNotifier.channel.canPost(applicationContext)) return
        val seen = history.seenUnlessSent(today) ?: return

        val items = loadDiscoverDigest(
            follows = preferences.discoverFollows,
            seen = seen,
            today = today,
            fetchPapers = {
                gatherDigestPapers(today, seen) { day -> source.fetchPapers(PaperEdition.OnDate(day), page = 0).entries }
            },
            fetchPosts = { source.fetch(DiscoverFeed.BLOG, page = 0).entries }
        )
        if (items.isEmpty()) return

        // A picture only makes it nicer: without one the papers still arrive.
        val cover = runCatching { withTimeoutOrNull(8_000) { repository.thumbnail(items.first().entry, online = true, target = 720) } }.getOrNull()
        val picture = runCatching { DailyPictures.papers(preferences, cover) }.getOrNull()
        currentCoroutineContext().ensureActive()
        // Persist a successful delivery even if WorkManager stops this worker immediately after posting.
        history.deliver(today, items) {
            settings.getSettings().discoverDigestEnabled && DiscoverDigestNotifier.post(applicationContext, items, picture)
        }
    }

    companion object {
        private const val OLD_WORK = "discover_daily_digest"
        val work = DailyWork(
            "discover_digest_at_time", DiscoverDigestWorker::class.java,
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build()
        )

        /** Versions up to 1.2.1 repeated 24 hours after being switched on, at any hour. */
        fun cancelOldSchedule(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(OLD_WORK)
        }
    }
}
