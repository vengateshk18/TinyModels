package com.ai.tinymodels.feature.discover

import com.ai.tinymodels.data.discover.PaperEdition

/** Whether a feed's Filter or Sort differs from the default, for the dot on the app bar icon. */
internal object DiscoverOptions {
    fun papersFiltered(edition: PaperEdition, filter: PaperFilter): Boolean =
        edition != PaperEdition.Latest || filter != PaperFilter.ALL

    fun papersSorted(sort: PaperSort): Boolean = sort != PaperSort.DEFAULT

    fun blogsFiltered(category: BlogCategory, tag: String): Boolean = category != BlogCategory.ALL || tag.isNotBlank()

    fun blogsSorted(oldestFirst: Boolean): Boolean = oldestFirst
}
