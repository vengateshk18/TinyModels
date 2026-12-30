package com.ai.tinymodels.feature.navigation

import android.net.Uri

/** Navigation routes for the single-activity app. */
object Routes {
    // Bottom-nav tab destinations
    const val HOME = "home"
    const val CHAT = "chat"
    const val MODELS = "models"
    const val DISCOVER = "discover"
    const val PAPER_PDF = "paper_pdf/{id}"
    /** Every web page: opened with LocalLinkOpener, never directly. */
    const val DEEP_LINK = "deep_link/{url}"
    fun deepLink(url: String) = "deep_link/${Uri.encode(url)}"
    const val DEV_NOTES = "dev_notes"
    const val IMAGE_COLLECTIONS = "image_collections"
    const val IMAGE_COLLECTION = "image_collection/{slug}"
    fun imageCollection(slug: String) = "image_collection/${Uri.encode(slug)}"
    const val DISCOVER_DETAIL = "discover_detail/{feed}/{id}"
    const val DISCOVER_ARTICLE = "discover_article/{id}"
    const val GAMES = "games"
    const val SETTINGS = "settings"
    const val APPEARANCE = "appearance_detail"
    const val FONT = "font_detail"
    const val CHAT_THINKING = "chat_thinking"
    const val CHAT_SEARCH = "chat_search"
    const val CHAT_PERFORMANCE = "chat_performance"
    const val CHAT_BACKGROUND = "chat_background"
    const val IMAGE_STUDIO = "image_studio"
    const val IMAGE_STUDIO_IN_CHAT = "image_studio/in_chat"
    const val IMAGE_MODELS = "image_models"
    const val IMAGE_CATALOG_DETAIL = "image_catalog_detail/{imageModelId}"
    fun imageCatalogDetail(id: String) = "image_catalog_detail/${Uri.encode(id)}"
    const val DOWNLOADED_IMAGE_MODEL_DETAIL = "downloaded_image_model_detail/{imageModelId}"
    fun downloadedImageModelDetail(id: String) = "downloaded_image_model_detail/${Uri.encode(id)}"
    const val ESSENTIAL_MODEL = "essential_model/{which}"
    fun essentialModel(which: String) = "essential_model/$which"
    const val IMAGE_STUDIO_WITH_MODEL = "image_studio/model/{imageModelId}"
    fun imageStudioWithModel(id: String) = "image_studio/model/${Uri.encode(id)}"
    const val IMAGE_GALLERY = "image_gallery"
    const val IMAGE_BENCHMARK = "image_benchmark"

    // Pushed (full-screen) routes
    const val MODEL_DETAILS = "model_details/{modelId}"
    const val COLLECTION_DETAIL = "collection_detail/{slug}"
    /** Every curated collection that has at least one downloadable model. */
    const val COLLECTIONS = "collections"
    const val DOWNLOADED_FILE_DETAIL = "downloaded_file_detail/{modelId}/{fileName}"
    const val CHAT_ROOM = "chat_room/{chatId}"
    const val CHAT_ROOM_WITH_PREF =
        "chat_room/{chatId}?preferredModelId={preferredModelId}&webSearch={webSearch}" +
            "&preferredFileName={preferredFileName}"
    const val VOICE_MODE = "voice_mode"
    const val VOICE_MODE_IN_CHAT = "voice_mode/in_chat"
    /** Tools & skills for the chat room below it on the back stack. */
    const val CHAT_TOOLS_IN_CHAT = "chat_tools/in_chat"

    fun isVoiceRoomOwner(route: String?): Boolean =
        route == CHAT_ROOM || route == CHAT_ROOM_WITH_PREF
    const val XO_GAME = "xo/{gameId}"
    /** Every game other than XO, keyed by its stored kind. */
    const val GAME = "game/{kind}/{gameId}"
    const val DOCUMENTS = "documents"
    const val TINY = "tiny"
    const val DAILY_CHALLENGE = "daily_challenge"
    const val DAILY_CHESS = "daily_chess"
    const val GAME_ACTIVITY = "game_activity/{tab}"
    fun gameActivity(tab: String) = "game_activity/" + Uri.encode(tab)
    const val DOWNLOADED_MODELS = "downloaded_models"
    const val DEVICE_INFO = "device_info"
    const val BENCHMARK = "benchmark"
    const val SERVER_GUIDE = "server_setup_api_guide"
    const val APP_SERVER = "app_server"
    const val APP_SERVER_WITH_PREF = "app_server?preferredFile={preferredFile}"
    fun serveModel(path: String) = "app_server?preferredFile=${Uri.encode(path)}"
    /** Full-screen replay of the first-run tour (opened from Settings). */
    const val ONBOARDING = "onboarding"
    const val STORAGE = "storage"
    const val PRIVACY = "privacy"
    const val SECURITY = "security"
    const val APP_LOCK = "app_lock"

    /** modelIds contain '/', so they must be URL-encoded for the path segment. */
    fun modelDetails(modelId: String) = "model_details/${Uri.encode(modelId)}"

    /** Collection slugs contain '/', so they must be URL-encoded for the path segment. */
    fun collectionDetail(slug: String) = "collection_detail/${Uri.encode(slug)}"

    /** Downloaded file detail route. */
    fun downloadedFileDetail(modelId: String, fileName: String) =
        "downloaded_file_detail/${Uri.encode(modelId)}/${Uri.encode(fileName)}"

    /** chatRoom route for a specific chat session. */
    fun chatRoom(chatId: String) = "chat_room/${Uri.encode(chatId)}"

    fun paperPdf(id: String) = "paper_pdf/${Uri.encode(id)}"
    fun discoverDetail(feed: String, id: String) = "discover_detail/$feed/${Uri.encode(id)}"
    fun discoverArticle(id: String) = "discover_article/${Uri.encode(id)}"

    fun xoGame(gameId: String = "new") = "xo/${Uri.encode(gameId)}"

    fun game(kind: String, gameId: String = "new") = "game/$kind/${Uri.encode(gameId)}"

    /** Opens a new chat with a selected model and, when supplied, a specific file. */
    fun chatRoomWithPreference(preferredModelId: String, preferredFileName: String? = null): String {
        val route = "chat_room/new?preferredModelId=${Uri.encode(preferredModelId)}&webSearch=false"
        return preferredFileName?.let { "$route&preferredFileName=${Uri.encode(it)}" } ?: route
    }

    /** chatRoom route that opens a new chat with web search already enabled. */
    fun chatRoomWithWebSearch(preferredModelId: String?): String {
        val encoded = preferredModelId?.let { Uri.encode(it) } ?: ""
        return "chat_room/new?preferredModelId=$encoded&webSearch=true"
    }
}
