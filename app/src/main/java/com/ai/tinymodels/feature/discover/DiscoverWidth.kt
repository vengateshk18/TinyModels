package com.ai.tinymodels.feature.discover

/** Portrait keeps readable line lengths; landscape uses the entire inset-safe pane. */
internal enum class DiscoverWidth(private val portraitMaxDp: Int) {
    FeedAndDetail(760),
    BlogReader(720),
    PaperReader(840);

    fun limitDp(landscape: Boolean): Int? = if (landscape) null else portraitMaxDp
}
