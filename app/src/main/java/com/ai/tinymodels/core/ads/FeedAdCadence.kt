package com.ai.tinymodels.core.ads

/** Index is zero-based within real results; headers, promotions and loading rows never count. */
internal fun feedAdFollows(index: Int, interval: Int): Boolean =
    index >= 0 && interval > 0 && index % interval == interval - 1
