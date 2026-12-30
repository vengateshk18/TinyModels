package com.ai.tinymodels.feature.web

import com.ai.tinymodels.data.discover.DiscoverFeeds

/** The app's own screen for a link that came from another app. */
internal sealed interface AppPage {
    data class Model(val id: String) : AppPage
    data class Paper(val id: String) : AppPage
    data class PaperPdf(val id: String) : AppPage
    data class Blog(val id: String) : AppPage
    data class Collection(val slug: String) : AppPage
    data object Models : AppPage
    data object Discover : AppPage

    /** No screen of our own: shown as a web page inside the app. */
    data class Web(val url: String) : AppPage
}

/** Sites the app offers to open. Keep in step with LinkEntryActivity in the manifest. */
internal val LINK_HOSTS = listOf("huggingface.co", "www.huggingface.co", "hf.co", "arxiv.org", "www.arxiv.org")

/** First words of Hugging Face addresses that are not the name of someone who publishes models. */
private val notPublishers = setOf(
    "api", "blog", "brand", "changelog", "chat", "collections", "datasets", "docs", "enterprise", "front", "huggingchat", "inference",
    "inference-endpoints", "inference-providers", "jobs", "join", "learn", "login", "logout", "models", "new", "notifications", "organizations",
    "papers", "posts", "pricing", "privacy", "search", "security", "settings", "spaces", "storage", "support", "tasks", "terms-of-service",
)
private val modelParts = setOf("tree", "blob", "resolve", "raw")
private val version = Regex("v\\d+$")

/** Where [link] leads, or null when it must not be opened at all. */
internal fun appPage(link: String): AppPage? {
    val url = (linkTarget(link) as? LinkTarget.Page)?.url ?: return null
    val site = url.removePrefix("https://").substringBefore('/').substringBefore('?').substringBefore('#').lowercase()
    val parts = url.removePrefix("https://").substringBefore('?').substringBefore('#').split('/').drop(1).filter { it.isNotEmpty() }
    val page = when (site) {
        "huggingface.co", "www.huggingface.co", "hf.co" -> huggingFacePage(parts)
        "arxiv.org", "www.arxiv.org" -> parts.takeIf { it.size == 2 && it[0] in setOf("abs", "pdf", "html") }
            ?.get(1)?.removeSuffix(".pdf")?.takeIf(DiscoverFeeds::isPaperId)?.let { AppPage.PaperPdf(it) }
        else -> null
    }
    return page ?: AppPage.Web(url)
}

private fun huggingFacePage(parts: List<String>): AppPage? {
    val first = parts.firstOrNull() ?: return null
    val second = parts.getOrNull(1)
    return when {
        first == "models" && second == null -> AppPage.Models
        first == "papers" -> when {
            second == null || second == "trending" || second == "date" -> AppPage.Discover
            DiscoverFeeds.isPaperId(second) && parts.size == 2 -> AppPage.Paper(second.replace(version, ""))
            else -> null
        }
        first == "blog" -> if (second == null) AppPage.Discover else DiscoverFeeds.blogId("/" + parts.joinToString("/"))?.let { AppPage.Blog(it) }
        first == "collections" -> parts.drop(1).joinToString("/").takeIf { parts.size == 3 && DiscoverFeeds.isRepoId(it) }?.let { AppPage.Collection(it) }
        first in notPublishers || second == null -> null
        parts.size > 2 && parts[2] !in modelParts -> null
        else -> "$first/$second".takeIf(DiscoverFeeds::isRepoId)?.let { AppPage.Model(it) }
    }
}

private val linkInText = Regex("https?://\\S+", RegexOption.IGNORE_CASE)

/** The first link in a shared message, without the punctuation of the sentence around it. */
internal fun linkIn(text: String?): String? = text?.let { linkInText.find(it)?.value?.trimEnd('.', ',', ')', ']', '>', '"', '\'', '!', ';') }
