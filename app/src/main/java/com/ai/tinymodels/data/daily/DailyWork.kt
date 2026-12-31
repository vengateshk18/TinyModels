package com.ai.tinymodels.data.daily

import androidx.work.Data
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import com.ai.tinymodels.domain.daily.DailySchedule
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * One worker a day around a local time. Every run asks for its next one, so waiting for a network
 * or a battery charge today never pushes tomorrow's notification later. No exact alarm is needed.
 */
internal class DailyWork(
    private val name: String,
    private val worker: Class<out CoroutineWorker>,
    private val constraints: Constraints = Constraints.NONE,
    private val input: Data = Data.EMPTY
) {
    /** Called when the app starts: leaves a run that is already waiting alone. */
    fun ensure(context: Context, time: LocalTime) = enqueue(context, time, ExistingPeriodicWorkPolicy.KEEP)

    /** Called when the user changes the time and at the end of each run. */
    fun schedule(context: Context, time: LocalTime) = enqueue(context, time, ExistingPeriodicWorkPolicy.UPDATE)

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(name)
    }

    private fun enqueue(context: Context, time: LocalTime, policy: ExistingPeriodicWorkPolicy) {
        val next = DailySchedule.next(ZonedDateTime.now(), time).toInstant().toEpochMilli()
        val request = PeriodicWorkRequest.Builder(worker, 1, TimeUnit.DAYS)
            .setConstraints(constraints)
            .setInputData(input)
            .setNextScheduleTimeOverride(next)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(name, policy, request)
    }
}
