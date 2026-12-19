package com.ai.tinymodels.core.ads

import com.ai.tinymodels.BuildConfig

internal enum class AdPlacement(val unitId: String) {
    Appearance(BuildConfig.AD_APPEARANCE),
    Font(BuildConfig.AD_FONT),
    ChatBackground(BuildConfig.AD_CHAT_BACKGROUND),
    ChatThinkingDisplay(BuildConfig.AD_CHAT_THINKING_DISPLAY),
    ChatWebSearch(BuildConfig.AD_CHAT_WEB_SEARCH),
    ChatModelPerformance(BuildConfig.AD_CHAT_MODEL_PERFORMANCE),
    CollectionDetail(BuildConfig.AD_COLLECTION_DETAIL),
    CollectionsList(BuildConfig.AD_COLLECTIONS_LIST),
    ImageModelList(BuildConfig.AD_IMAGE_MODEL_LIST),
    ImagePrompt(BuildConfig.AD_IMAGE_PROMPT),
    ImageGallery(BuildConfig.AD_IMAGE_GALLERY),
    ImageGalleryPreview(BuildConfig.AD_IMAGE_GALLERY_PREVIEW),
    ImageResult(BuildConfig.AD_IMAGE_RESULT),
    ServerDetail(BuildConfig.AD_SERVER_DETAIL),
    ModelDetail(BuildConfig.AD_MODEL_DETAIL),
    DownloadedModel(BuildConfig.AD_DOWNLOADED_MODEL),
    GameSetup(BuildConfig.AD_GAME_SETUP),
    PaperFirst(BuildConfig.AD_PAPER_1),
    PaperSecond(BuildConfig.AD_PAPER_2),
    BlogFirst(BuildConfig.AD_BLOG_1),
    BlogSecond(BuildConfig.AD_BLOG_2),
    BenchmarkInfo(BuildConfig.AD_BENCHMARK_INFO),
    BenchmarkResult(BuildConfig.AD_BENCHMARK_RESULT),
    BenchmarkRunning(BuildConfig.AD_BENCHMARK_RUNNING),
    BlogsList(BuildConfig.AD_BLOGS_LIST),
    DeviceInfo(BuildConfig.AD_DEVICE_INFO),
    DownloadedModelsList(BuildConfig.AD_DOWNLOADED_MODELS_LIST),
    Home(BuildConfig.AD_HOME),
    ModelsList(BuildConfig.AD_MODELS_LIST),
    PapersList(BuildConfig.AD_PAPERS_LIST),
    Storage(BuildConfig.AD_STORAGE)
}
