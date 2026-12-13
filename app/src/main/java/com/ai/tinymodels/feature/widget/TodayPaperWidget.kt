package com.ai.tinymodels.feature.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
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
import androidx.glance.unit.ColorProvider
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.DiscoverDigestNotifier
import com.ai.tinymodels.core.network.NetworkMonitor
import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.discover.DiscoverSource
import com.ai.tinymodels.data.discover.TodayPaper
import com.ai.tinymodels.data.discover.DiscoverFeeds
import com.ai.tinymodels.feature.applock.AppLockManager
import com.ai.tinymodels.feature.discover.PaperReadingPositions
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface TodayPaperEntryPoint {
    fun discoverSource(): DiscoverSource
    fun networkMonitor(): NetworkMonitor
    fun readingPositions(): PaperReadingPositions
    fun appLockManager(): AppLockManager
}

/** Home-screen widget showing the most upvoted paper of the day, laid out like the Home screen card. */
class TodayPaperWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = EntryPointAccessors.fromApplication(context.applicationContext, TodayPaperEntryPoint::class.java)
        val source = entryPoint.discoverSource()
        val online = entryPoint.networkMonitor().isOnline.value
        val paper = widgetDataOrNull { TodayPaper.load(source, online, System.currentTimeMillis()) }
            ?.takeIf { DiscoverFeeds.isPaperId(it.id) }
        val artwork = paper?.let { widgetDataOrNull { source.thumbnail(it, online, 1080) } }
        val lock = entryPoint.appLockManager().enabled
        val reading = if (lock.value) null
            else paper?.let { paperReadingCue(entryPoint.readingPositions().position(it.id)) }
        val state = paperWidgetState(paper != null, paper?.submittedAt.orEmpty(), LocalDate.now(ZoneOffset.UTC).toString(), online)
        provideContent {
            val locked by lock.collectAsState()
            GlanceTheme {
                TodayPaperContent(context, paper, artwork, state, reading.takeUnless { locked })
            }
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

private suspend fun <T> widgetDataOrNull(read: suspend () -> T): T? = try {
    read()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}

@Composable
private fun TodayPaperContent(
    context: Context,
    paper: DiscoverEntry?,
    artwork: Bitmap?,
    state: PaperWidgetState,
    reading: PaperReadingCue?
) {
    val open = if (paper == null) WidgetNavigation.openDiscover(context)
        else DiscoverDigestNotifier.openIntent(context, DiscoverFeed.PAPERS, paper.id)
    val layout = currentWidgetLayout()
    val colors = GlanceTheme.colors
    val heading = context.getString(
        if (state == PaperWidgetState.RECENT) R.string.widget_paper_recent else R.string.today_paper_title
    )
    val title = paper?.title ?: context.getString(
        if (state == PaperWidgetState.OFFLINE) R.string.widget_paper_offline else R.string.today_paper_empty
    )
    val action = context.getString(when {
        paper == null -> R.string.discover_title
        reading?.continueReading == true -> R.string.today_paper_continue
        else -> R.string.today_paper_read
    })

    WidgetCard(layout, actionStartActivity(open), cornerRadius = 22) {
        val cover = layout.paperCoverSize
        if (cover > 0) {
            PaperCover(context, layout, artwork, paper?.upvotes?.takeIf { layout.paperBadge })
            Spacer(GlanceModifier.width(layout.paperGap.dp))
        }
        Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WidgetSymbol(R.drawable.widget_icon_premium, colors.tertiary, size = 14)
                Spacer(GlanceModifier.width(4.dp))
                Text(heading, style = TextStyle(color = colors.tertiary, fontWeight = FontWeight.Bold, fontSize = 12.sp),
                    maxLines = 1)
            }
            Spacer(GlanceModifier.height(4.dp))
            Text(title.take(280), style = TextStyle(color = colors.onSurface, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                maxLines = layout.paperTitleLines)
            val summary = paper?.takeaway?.ifBlank { paper.summary }.orEmpty()
            // An unsure title estimate gets one spare line, so the summary can never push the action row out of the card.
            val estimated = layout.paperTitleLinesFor(title)
            val reserved = if (estimated < layout.paperTitleLines) estimated + 1 else estimated
            val summaryLines = layout.paperSummaryLines(reserved, reading?.percent != null)
            if (summary.isNotBlank() && summaryLines > 0) {
                Spacer(GlanceModifier.height(4.dp))
                Text(summary.take(600), style = TextStyle(color = colors.onSurfaceVariant, fontSize = 12.sp),
                    maxLines = summaryLines)
            }
            val percent = reading?.percent
            if (percent != null) {
                Spacer(GlanceModifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinearProgressIndicator(percent / 100f, GlanceModifier.defaultWeight().height(4.dp),
                        color = colors.primary, backgroundColor = colors.secondaryContainer)
                    Spacer(GlanceModifier.width(8.dp))
                    Text("$percent%", style = TextStyle(color = colors.onSurfaceVariant, fontSize = 11.sp), maxLines = 1)
                }
            }
            // Pushes the action to the bottom edge so any extra height is spread out instead of left as a gap.
            Spacer(GlanceModifier.defaultWeight())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(action, modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(color = colors.primary, fontWeight = FontWeight.Medium, fontSize = 14.sp), maxLines = 1)
                WidgetSymbol(R.drawable.widget_icon_arrow, colors.primary, size = 16)
            }
        }
    }
}

/**
 * The Home card's cover: artwork or the award mark, with the upvote pill in the bottom corner. The launcher's reported
 * size is only approximate, so the cover is [width] wide and takes the full height rather than assuming a square.
 */
@Composable
private fun PaperCover(context: Context, layout: WidgetLayout, artwork: Bitmap?, upvotes: Int?) {
    val colors = GlanceTheme.colors
    val width = layout.paperCoverSize
    val density = context.resources.displayMetrics.density
    // Cropped and scaled to the cover's exact pixels here, so the launcher never has to stretch or resample it.
    val image = remember(artwork, width, layout.paperCoverHeight, density) {
        artwork?.fittedTo((width * density).toInt(), (layout.paperCoverHeight * density).toInt())
    }
    Box(
        modifier = GlanceModifier.width(width.dp).fillMaxHeight().cornerRadius(16.dp).background(colors.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        if (image == null) {
            WidgetSymbol(R.drawable.widget_icon_premium, colors.onPrimaryContainer, size = 24)
        } else {
            Image(ImageProvider(image), contentDescription = null,
                modifier = GlanceModifier.fillMaxSize().cornerRadius(16.dp), contentScale = ContentScale.Crop)
        }
        if (upvotes != null) {
            Box(modifier = GlanceModifier.fillMaxSize().padding(5.dp), contentAlignment = Alignment.BottomStart) {
                Row(
                    modifier = GlanceModifier.cornerRadius(8.dp).background(Color.Black.copy(alpha = .55f))
                        .padding(start = 3.dp, end = 5.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WidgetSymbol(R.drawable.widget_icon_upvote, ColorProvider(Color.White), size = 13)
                    Text(upvotes.toString(),
                        style = TextStyle(color = ColorProvider(Color.White), fontWeight = FontWeight.Bold, fontSize = 11.sp),
                        maxLines = 1)
                }
            }
        }
    }
}

/** Crops to the box's proportions and scales down (never up) to the box's pixel size; falls back to the original. */
private fun Bitmap.fittedTo(boxWidth: Int, boxHeight: Int): Bitmap {
    val crop = coverCrop(width, height, boxWidth, boxHeight)
    return try {
        val cropped = Bitmap.createBitmap(this, crop.x, crop.y, crop.width, crop.height)
        if (boxWidth in 1 until crop.width) {
            Bitmap.createScaledBitmap(cropped, boxWidth, boxHeight, true)
        } else cropped
    } catch (_: IllegalArgumentException) {
        this
    } catch (_: OutOfMemoryError) {
        this
    }
}
