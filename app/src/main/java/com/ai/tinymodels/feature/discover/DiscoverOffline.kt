package com.ai.tinymodels.feature.discover

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.feed.FeedAnimation
import com.ai.tinymodels.core.ui.feed.FeedMessage
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode

internal val DiscoverFeedMessage.animation: FeedAnimation
    get() = if (this == DiscoverFeedMessage.OFFLINE_EMPTY) FeedAnimation.OFFLINE else FeedAnimation.EMPTY

/** What can still be read of a paper or a post without a connection. */
internal enum class OfflineDetail(@StringRes val message: Int) {
    SAVED(R.string.discover_offline_saved),
    /** The title and summary are here, the text of the post is not. */
    PREVIEW_ONLY(R.string.discover_offline_empty),
    NOTHING_SAVED(R.string.discover_offline_empty)
}

internal fun offlineDetail(online: Boolean, hasEntry: Boolean, isBlog: Boolean, hasArticle: Boolean): OfflineDetail? = when {
    online -> null
    !hasEntry -> OfflineDetail.NOTHING_SAVED
    isBlog && !hasArticle -> OfflineDetail.PREVIEW_ONLY
    else -> OfflineDetail.SAVED
}

/** Above content that is shown from memory: Tiny dozes until the connection is back. */
@Composable
internal fun OfflineBanner(@StringRes message: Int) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tiny(FeedAnimation.OFFLINE.mood, Modifier.size(76.dp))
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.discover_offline_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(stringResource(message), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Preview(widthDp = 400)
@Composable
internal fun OfflineStatesPreview() = TinyModelsTheme(ThemeMode.LIGHT, AppTheme.GITHUB, dynamicColor = false) {
    Column(Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        OfflineBanner(OfflineDetail.SAVED.message)
        OfflineBanner(OfflineDetail.PREVIEW_ONLY.message)
        FeedMessage(FeedAnimation.OFFLINE, stringResource(R.string.discover_offline_title), stringResource(R.string.discover_article_offline))
    }
}
