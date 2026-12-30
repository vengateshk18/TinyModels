package com.ai.tinymodels.feature.models

import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.ModelFeed
import com.ai.tinymodels.domain.model.ModelFilter

/** Small rules behind the Models app bar: local search and the "changed" dot on Filter & sort. */
object ModelsListOptions {
    fun filtered(filter: ModelFilter, tag: String?): Boolean = filter != ModelFilter.ALL || tag != null

    fun sorted(feed: ModelFeed): Boolean = feed != ModelFeed.POPULAR
}
