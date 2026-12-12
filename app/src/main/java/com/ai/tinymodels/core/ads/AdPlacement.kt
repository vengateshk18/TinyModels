package com.ai.tinymodels.core.ads

import com.ai.tinymodels.BuildConfig

internal enum class AdPlacement(val unitId: String) {
    CollectionDetail(BuildConfig.AD_COLLECTION_DETAIL),
    ModelDetail(BuildConfig.AD_MODEL_DETAIL),
    DownloadedModel(BuildConfig.AD_DOWNLOADED_MODEL),
    GameSetup(BuildConfig.AD_GAME_SETUP),
    PaperFirst(BuildConfig.AD_PAPER_1),
    PaperSecond(BuildConfig.AD_PAPER_2),
    BlogFirst(BuildConfig.AD_BLOG_1),
    BlogSecond(BuildConfig.AD_BLOG_2)
}
