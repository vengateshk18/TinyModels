package com.ai.tinymodels.core.play

object PlayStoreLinks {
    /** The app's Play Store page (opens the Play app when installed). */
    fun listingUrl(packageName: String): String =
        "https://play.google.com/store/apps/details?id=$packageName"
}
