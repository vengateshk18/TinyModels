package com.ai.tinymodels.feature.web

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.UriHandler

/** Opens a link the app's way: web pages in [DeepLinkScreen], mail and phone links in their own app. */
fun interface LinkOpener {
    fun open(url: String)
}

/**
 * The one way out of a screen to the web. Unlike Compose's own link handler, it also reaches into
 * bottom sheets and dialogs, which put Android's handler back.
 */
val LocalLinkOpener = staticCompositionLocalOf { LinkOpener { } }

internal class AppLinkOpener(private val context: Context, private val onPage: (String) -> Unit) : LinkOpener, UriHandler {
    /** Links in chat replies are written by a model, so an unsafe or broken one is simply not opened. */
    override fun open(url: String) {
        when (val target = linkTarget(url)) {
            is LinkTarget.Page -> onPage(target.url)
            is LinkTarget.App -> openOutside(context, target.url)
            LinkTarget.Blocked -> Unit
        }
    }

    override fun openUri(uri: String) = open(uri)
}

/** Hands [url] to another app; false when the phone has none for it. */
internal fun openOutside(context: Context, url: String, packageName: String? = null): Boolean = runCatching {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.isSuccess

/** Always a browser: without the selector Android could hand the link straight back to this app. */
internal fun openInBrowser(context: Context, url: String): Boolean = runCatching {
    val browser = Intent(Intent.ACTION_VIEW, Uri.fromParts("https", "", null)).addCategory(Intent.CATEGORY_BROWSABLE)
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply { selector = browser })
}.isSuccess

/** The app's page in the Play Store app, where people can rate and update; false without that app. */
fun openPlayStore(context: Context): Boolean =
    openOutside(context, "market://details?id=${context.packageName}", packageName = "com.android.vending")
