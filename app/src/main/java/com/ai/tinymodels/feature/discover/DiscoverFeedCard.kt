package com.ai.tinymodels.feature.discover

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.data.discover.DiscoverFeed
import java.text.NumberFormat

@Composable
internal fun DiscoverFeedCard(
    entry: DiscoverEntry,
    feed: DiscoverFeed,
    online: Boolean,
    artwork: suspend (DiscoverEntry) -> Bitmap?,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val papers = feed == DiscoverFeed.PAPERS
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FeedCardArtwork(entry, online, if (papers) ContentScale.Fit else ContentScale.Crop, artwork)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                val byline = if (papers) entry.authors.ifBlank { entry.organization } else entryByline(entry)
                if (byline.isNotBlank()) {
                    Text(
                        byline,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val excerpt = entry.takeaway.ifBlank { entry.summary }
                if (excerpt.isNotBlank()) {
                    Text(
                        excerpt,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            FeedCardFooter(entry, feed)
        }
    }
}

@Composable
private fun FeedCardArtwork(
    entry: DiscoverEntry,
    online: Boolean,
    contentScale: ContentScale,
    artwork: suspend (DiscoverEntry) -> Bitmap?,
) {
    if (entry.thumbnail.isBlank()) return
    key(entry.thumbnail) {
        val bitmap by produceState<Bitmap?>(null, online) { value = artwork(entry) }
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = remember(image) { image.asImageBitmap() },
                contentDescription = null,
                modifier = Modifier.fillMaxWidth().height(116.dp).clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentScale = contentScale,
            )
        }
    }
}

@Composable
private fun FeedCardFooter(entry: DiscoverEntry, feed: DiscoverFeed) {
    val locale = LocalResources.current.configuration.locales[0]
    val date = publicationDate(entry.date, locale)
    val hasCode = feed == DiscoverFeed.PAPERS && !entry.githubRepo.isNullOrBlank()
    val blogTags = if (feed == DiscoverFeed.BLOG) blogCardTags(entry) else emptyList()
    val upvotes = entry.upvotes
    if (date == null && !hasCode && blogTags.isEmpty() && upvotes == null) return

    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.labelMedium
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(color = colors.outlineVariant)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (date != null) Text(date, color = colors.onSurfaceVariant, style = style)
                if (hasCode) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Filled.Code, null, Modifier.size(16.dp), tint = colors.primary)
                        Text(stringResource(R.string.discover_with_code), color = colors.primary, style = style)
                    }
                }
                blogTags.forEach { tag ->
                    val label = when (tag) {
                        CardTag.Changelog -> stringResource(R.string.discover_changelog)
                        CardTag.Community -> stringResource(R.string.discover_community)
                        is CardTag.ReadMinutes -> pluralStringResource(R.plurals.discover_read_minutes, tag.minutes, tag.minutes)
                    }
                    val color = if (tag is CardTag.ReadMinutes) colors.onSurfaceVariant else colors.primary
                    Text(label, color = color, style = style)
                }
            }
            if (upvotes != null) {
                val count = remember(locale, upvotes) { NumberFormat.getIntegerInstance(locale).format(upvotes) }
                val label = pluralStringResource(R.plurals.discover_upvotes, upvotes, upvotes)
                Row(
                    modifier = Modifier.clearAndSetSemantics { contentDescription = label },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(Icons.Filled.KeyboardArrowUp, null, Modifier.size(16.dp), tint = colors.primary)
                    Text(count, color = colors.onSurfaceVariant, style = style)
                }
            }
        }
    }
}
