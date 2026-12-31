package com.ai.tinymodels.core.ads

/** Index is zero-based within real results; headers, promotions and loading rows never count. */
internal fun feedAdFollows(index: Int, interval: Int): Boolean =
    index >= 0 && interval > 0 && index % interval == interval - 1

/** One ad after every second item, as asked, but never more than [LIST_ADS_MOST] in one list: more would only load unseen. */
internal fun listAdFollows(index: Int): Boolean = feedAdFollows(index, 2) && index / 2 < LIST_ADS_MOST

internal const val LIST_ADS_MOST = 6
