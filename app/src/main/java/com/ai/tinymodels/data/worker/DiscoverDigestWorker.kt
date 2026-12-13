package com.ai.tinymodels.data.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ai.tinymodels.core.common.DiscoverDigestNotifier
import com.ai.tinymodels.data.discover.DiscoverDigestHistory
import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.discover.DiscoverSource
import com.ai.tinymodels.data.discover.PaperEdition
import com.ai.tinymodels.data.discover.loadDiscoverDigest
import com.ai.tinymodels.domain.repository.SettingsRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext

@HiltWorker
internal class DiscoverDigestWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val source: DiscoverSource,
    private val settings: SettingsRepository,
    private val history: DiscoverDigestHistory
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result = try {
        deliverDigest()
        Result.success()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        if (runAttemptCount < 2) Result.retry() else Result.success()
    }

    private suspend fun deliverDigest() {
        val today = LocalDate.now(ZoneOffset.UTC)
        val preferences = settings.getSettings()
        if (!preferences.discoverDigestEnabled || !DiscoverDigestNotifier.canPost(applicationContext)) return
        val seen = history.seenUnlessSent(today) ?: return

        val items = loadDiscoverDigest(
            follows = preferences.discoverFollows,
            seen = seen,
            today = today,
            fetchPapers = { latestPapers(today) },
            fetchPosts = { source.fetch(DiscoverFeed.BLOG, page = 0).entries }
        )
        if (items.isEmpty()) return

        currentCoroutineContext().ensureActive()
        // Persist a successful delivery even if WorkManager stops this worker immediately after posting.
        history.deliver(today, items) {
            settings.getSettings().discoverDigestEnabled && DiscoverDigestNotifier.post(applicationContext, items)
        }
    }

    private suspend fun latestPapers(today: LocalDate): List<DiscoverEntry> {
        // A UTC day may have no edition yet, including weekends.
        for (daysBack in 0L..3L) {
            val edition = PaperEdition.OnDate(today.minusDays(daysBack))
            val page = source.fetchPapers(edition, page = 0)
            if (page.entries.isNotEmpty()) return page.entries
        }
        return emptyList()
    }

    companion object {
        private const val UNIQUE_WORK = "discover_daily_digest"

        fun syncSchedule(context: Context, enabled: Boolean) {
            val manager = WorkManager.getInstance(context)
            if (enabled) {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build()
                val request = PeriodicWorkRequestBuilder<DiscoverDigestWorker>(1, TimeUnit.DAYS)
                    .setConstraints(constraints)
                    .build()
                manager.enqueueUniquePeriodicWork(UNIQUE_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
            } else {
                manager.cancelUniqueWork(UNIQUE_WORK)
            }
        }
    }
}
