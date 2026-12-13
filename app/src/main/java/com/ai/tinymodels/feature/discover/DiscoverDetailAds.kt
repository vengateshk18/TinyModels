package com.ai.tinymodels.feature.discover

import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.data.discover.DiscoverFeed

internal fun detailAds(feed: DiscoverFeed): Pair<AdPlacement, AdPlacement> = when (feed) {
    DiscoverFeed.PAPERS -> AdPlacement.PaperFirst to AdPlacement.PaperSecond
    DiscoverFeed.BLOG -> AdPlacement.BlogFirst to AdPlacement.BlogSecond
}
