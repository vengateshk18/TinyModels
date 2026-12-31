package com.ai.tinymodels.core.common

import android.graphics.Bitmap
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.startup.appEntryIntent
import com.ai.tinymodels.data.discover.DiscoverDigestItem
import com.ai.tinymodels.data.discover.DiscoverDigestTarget
import com.ai.tinymodels.data.discover.DiscoverFeed

/** The daily papers and posts. The best pick is the headline, so the notification says something real. */
internal object DiscoverDigestNotifier {
    val channel = DailyChannel("discover_digest", R.string.discover_digest_title)
    private const val OPEN_ACTION = "com.ai.tinymodels.action.OPEN_DISCOVER_DIGEST"
    private const val FEED = "discover_feed"
    private const val ENTRY_ID = "discover_entry_id"

    /** Opens a paper or post's detail screen; shared by the digest and the Today's top paper widget. */
    internal fun openIntent(context: Context, feed: DiscoverFeed, id: String): Intent =
        appEntryIntent(context).apply {
            action = OPEN_ACTION
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(FEED, feed.name)
            putExtra(ENTRY_ID, id)
        }

    fun target(intent: Intent?): DiscoverDigestTarget? {
        if (intent?.action != OPEN_ACTION) return null
        return DiscoverDigestTarget.restore(intent.getStringExtra(FEED), intent.getStringExtra(ENTRY_ID))
    }

    fun post(context: Context, items: List<DiscoverDigestItem>, picture: Bitmap? = null): Boolean {
        val first = items.first()
        val more = items.size - 1
        return channel.post(context, openIntent(context, first.feed, first.entry.id), picture = picture, action = R.string.reader_read_now) { text ->
            setContentTitle(first.entry.title)
            setContentText(
                if (more > 0) text.resources.getQuantityString(R.plurals.discover_digest_more, more, more)
                else text.getString(R.string.discover_digest_title)
            )
            setSubText(text.getString(R.string.discover_digest_title))
            if (picture == null) setStyle(NotificationCompat.InboxStyle().also { style ->
                items.forEach { style.addLine(it.entry.title) }
            }.setBigContentTitle(text.getString(R.string.discover_digest_today)))
        }
    }
}
