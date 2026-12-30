package com.ai.tinymodels.feature.web

/** Where a tapped link goes. */
internal sealed interface LinkTarget {
    /** A web page: opens inside the app. */
    data class Page(val url: String) : LinkTarget

    /** Mail, phone and store links belong to their own app. */
    data class App(val url: String) : LinkTarget
    data object Blocked : LinkTarget
}

private val scheme = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):(.*)$", RegexOption.DOT_MATCHES_ALL)
private val host = Regex("[^\\s@\\\\]+")
private val appSchemes = setOf("mailto", "tel", "market")

/** Pages always load over https. Links that run code, open files or hide their real site are refused. */
internal fun linkTarget(raw: String): LinkTarget {
    val link = raw.trim()
    val match = scheme.find(link)
        ?: return if (link.startsWith("www.", ignoreCase = true)) linkTarget("https://$link") else LinkTarget.Blocked
    val (name, rest) = match.destructured
    return when (name.lowercase()) {
        "http", "https" -> {
            val site = rest.takeIf { it.startsWith("//") }?.drop(2)?.substringBefore('/')?.substringBefore('?')?.substringBefore('#').orEmpty()
            if (host.matches(site)) LinkTarget.Page("https:$rest") else LinkTarget.Blocked
        }
        in appSchemes -> LinkTarget.App(link)
        else -> LinkTarget.Blocked
    }
}

/** The site's name without "www." and port, for the bar. */
internal fun linkHost(url: String): String = url.substringAfter("://", "").substringBefore('/').substringBefore('?')
    .substringBefore('#').substringBefore(':').removePrefix("www.")
