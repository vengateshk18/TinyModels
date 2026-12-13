package com.ai.tinymodels.feature.discover

import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.feedAdFollows
import com.ai.tinymodels.data.discover.DiscoverFeed

/** Index into the filtered, paged entries, never the surrounding list of controls/notices. */
internal fun discoverFeedAdAfter(feed: DiscoverFeed, index: Int): AdPlacement? {
    if (!feedAdFollows(index, interval = 3)) return null
    return when (feed) {
        DiscoverFeed.PAPERS -> AdPlacement.PapersList
        DiscoverFeed.BLOG -> AdPlacement.BlogsList
    }
}
