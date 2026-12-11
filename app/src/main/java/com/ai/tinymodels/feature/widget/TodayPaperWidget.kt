package com.ai.tinymodels.feature.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.ai.tinymodels.MainActivity
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.DiscoverDigestNotifier
import com.ai.tinymodels.core.network.NetworkMonitor
import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.discover.DiscoverSource
import com.ai.tinymodels.data.discover.TodayPaper
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface TodayPaperEntryPoint {
    fun discoverSource(): DiscoverSource
    fun networkMonitor(): NetworkMonitor
}

/** Home-screen widget showing the most upvoted paper of the day. */
class TodayPaperWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = EntryPointAccessors.fromApplication(context.applicationContext, TodayPaperEntryPoint::class.java)
        val source = entryPoint.discoverSource()
        val online = entryPoint.networkMonitor().isOnline.value
        val paper = runCatching { TodayPaper.load(source, online, System.currentTimeMillis()) }.getOrNull()
        val artwork = paper?.let { runCatching { source.thumbnail(it, online, 360) }.getOrNull() }
        provideContent {
            GlanceTheme { TodayPaperContent(context, paper, artwork) }
        }
    }

    companion object {
        fun requestUpdate(context: Context) {
            CoroutineScope(Dispatchers.Default).launch {
                runCatching { TodayPaperWidget().updateAll(context.applicationContext) }
            }
        }
    }
}

class TodayPaperWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayPaperWidget()
}

@Composable
private fun TodayPaperContent(context: Context, paper: DiscoverEntry?, artwork: Bitmap?) {
    val open = if (paper != null) {
        DiscoverDigestNotifier.openIntent(context, DiscoverFeed.PAPERS, paper.id)
    } else {
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
    }
    Row(
        modifier = GlanceModifier.fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(24.dp)
            .clickable(actionStartActivity(open))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
            Text(
                context.getString(R.string.today_paper_title),
                style = TextStyle(color = GlanceTheme.colors.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp),
                maxLines = 1
            )
            Spacer(GlanceModifier.height(6.dp))
            Text(
                paper?.title ?: context.getString(R.string.today_paper_empty),
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp),
                maxLines = 3,
                modifier = GlanceModifier.defaultWeight()
            )
            val meta = paper?.let { entry ->
                listOfNotNull(
                    entry.upvotes?.let { context.resources.getQuantityString(R.plurals.discover_upvotes, it, it) },
                    entry.authors.split(", ").firstOrNull()?.takeIf(String::isNotBlank)
                ).joinToString(" · ")
            } ?: context.getString(R.string.today_paper_open_discover)
            Text(
                meta,
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp),
                maxLines = 1
            )
        }
        if (artwork != null) {
            Spacer(GlanceModifier.width(12.dp))
            Box(GlanceModifier.size(84.dp).cornerRadius(16.dp)) {
                Image(
                    ImageProvider(artwork),
                    contentDescription = null,
                    modifier = GlanceModifier.size(84.dp),
                    contentScale = ContentScale.Crop
                )
            }
        }
    }
}
