package com.ai.tinymodels.core.play

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.ai.tinymodels.core.common.TinyLog
import com.google.android.play.core.review.ReviewManagerFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

/**
 * Thin wrapper around the Play In-App Review API.
 *
 * The dialog itself is drawn by the Play Store, so it only appears for builds
 * installed from Play (internal/closed/open testing or production) and only
 * when Google's own quota allows it. A sideloaded debug build is expected to
 * show nothing — [TinyLog] records the decision so that is distinguishable from
 * a bug in the app.
 */
@Singleton
class InAppReviewManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Records one successful chat completion and returns true when review should be requested. */
    fun recordSuccessfulChatAndShouldPrompt(): Boolean {
        val completions = prefs.getInt(KEY_COMPLETIONS, 0) + 1
        val promptedAt = prefs.getLong(KEY_PROMPTED_AT, 0L)
        prefs.edit().putInt(KEY_COMPLETIONS, completions).apply()

        val shouldPrompt = ReviewPromptPolicy.shouldPrompt(
            completions = completions,
            lastPromptedAtMs = promptedAt,
            nowMs = System.currentTimeMillis()
        )
        TinyLog.i(
            TAG,
            "review decision: completions=$completions promptedAt=$promptedAt shouldPrompt=$shouldPrompt"
        )
        return shouldPrompt
    }

    fun markPrompted() {
        prefs.edit().putLong(KEY_PROMPTED_AT, System.currentTimeMillis()).apply()
    }

    suspend fun launchReview(activity: Activity) {
        try {
            TinyLog.i(TAG, "requesting Play in-app review flow")
            val manager = ReviewManagerFactory.create(activity)
            val reviewInfo = manager.requestReviewFlow().await()
            manager.launchReviewFlow(activity, reviewInfo).await()
            TinyLog.i(TAG, "Play in-app review flow finished")
        } catch (e: Exception) {
            // No Play Store (sideloaded/debug build) or the quota is exhausted.
            // Fall back to the listing so the user can still leave feedback.
            TinyLog.w(TAG, "Play in-app review unavailable", e)
            openPlayStoreListing(activity)
        } finally {
            // Mark even on failure: retrying on every reply would nag, and the
            // fallback already pointed the user at the store listing.
            markPrompted()
        }
    }

    fun openPlayStoreListing(activity: Activity) {
        val uri = Uri.parse("https://play.google.com/store/apps/details?id=${activity.packageName}")
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: Exception) {
            // ignore
        }
    }

    private companion object {
        const val TAG = "InAppReview"
        const val PREFS = "in_app_review"
        const val KEY_COMPLETIONS = "successful_chat_completions"
        const val KEY_PROMPTED_AT = "prompted_at_ms"
    }
}
