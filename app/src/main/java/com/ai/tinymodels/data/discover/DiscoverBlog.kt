package com.ai.tinymodels.data.discover

import com.ai.tinymodels.core.network.PageReader
import com.ai.tinymodels.core.network.WebSearchParser
import java.net.URI
import org.json.JSONArray
import org.json.JSONObject

internal data class DiscoverArticle(
    val preview: String,
    val thumbnail: String = "",
    val authors: String = "",
    val upvotes: Int? = null,
    val title: String = "",
    val readingMinutes: Int? = null
) {
    fun applyTo(entry: DiscoverEntry) = entry.copy(
        title = title.ifBlank { entry.title },
        thumbnail = thumbnail.ifBlank { entry.thumbnail },
        authors = authors.ifBlank { entry.authors },
        upvotes = upvotes ?: entry.upvotes,
        readingMinutes = readingMinutes ?: entry.readingMinutes
    )
}

internal object DiscoverBlog {
    private const val BASE = "https://huggingface.co"
    private val hydrated = Regex("""<[^>]+\bdata-target="([^"]+)"[^>]*\bdata-props="([^"]*)"[^>]*>""")
    private val metadata = Regex("""<meta\b[^>]*\bproperty="og:image"[^>]*\bcontent="([^"]*)"[^>]*>""",
        RegexOption.IGNORE_CASE)
    private val headline = Regex("""<meta\b[^>]*\bproperty="og:title"[^>]*\bcontent="([^"]*)"[^>]*>""", RegexOption.IGNORE_CASE)
    // Older posts mark the body hf-sanitized; current posts use blog-content.
    private val articleBody = Regex("""<div\b[^>]*class="(?:[^"]*\s)?(?:hf-sanitized|blog-content)(?:\s[^"]*)?"[^>]*>""", RegexOption.IGNORE_CASE)
    private val divTag = Regex("""</?div\b[^>]*>""", RegexOption.IGNORE_CASE)

    fun page(body: String): DiscoverPage {
        val index = JSONObject(body)
        val current = index.getInt("pageIndex")
        val pageSize = index.getInt("numItemsPerPage")
        val total = index.getInt("numTotalItems")
        require(current >= 0 && pageSize > 0 && total >= 0)
        val items = index.getJSONArray("allBlogs")
        val entries = items.objects().mapNotNull { item ->
            val id = DiscoverFeeds.blogId(item.optString("url")) ?: return@mapNotNull null
            val title = item.optString("title").takeIf(String::isNotBlank) ?: return@mapNotNull null
            val tags = item.optJSONArray("tags")
            DiscoverEntry(id, title, item.optString("publishedAt"),
                authors = item.optJSONArray("authorsData").objects().mapNotNull(::authorName).distinct().joinToString(", "),
                thumbnail = imageUrl(item.optString("thumbnail")).orEmpty(),
                upvotes = item.optInt("upvotes", -1).takeIf { it >= 0 },
                tags = (0 until (tags?.length() ?: 0)).mapNotNull { tags?.optString(it)?.takeIf(String::isNotBlank) },
                community = !item.optBoolean("canonical", true),
                changelog = item.optBoolean("isHFChangelog"),
                organization = item.optJSONObject("organization")?.let {
                    it.optString("fullname").ifBlank { it.optString("name") }
                }.orEmpty(),
                comments = item.optInt("numComments", -1).takeIf { it >= 0 },
                readingMinutes = item.optInt("readingTimeMinutes").takeIf { it > 0 })
        }.distinctBy(DiscoverEntry::id)
        require(items.length() == 0 || entries.isNotEmpty())
        return DiscoverPage(entries, (current + 1).takeIf { entries.isNotEmpty() && it.toLong() * pageSize < total })
    }

    fun withArtwork(feed: DiscoverPage, html: String): DiscoverPage {
        val index = props(html, "Articles") ?: return feed
        val entries = (index.optJSONArray("communityBlogPosts").objects() + index.optJSONArray("allBlogs").objects())
            .associateBy { it.optString("url") }
        return feed.copy(entries = feed.entries.map { entry ->
            val item = entries["/blog/${entry.id}"] ?: return@map entry
            entry.copy(thumbnail = imageUrl(item.optString("thumbnail")) ?: entry.thumbnail,
                authors = item.optJSONArray("authorsData").objects().mapNotNull(::authorName).distinct().joinToString(", "),
                upvotes = item.optInt("upvotes", -1).takeIf { it >= 0 } ?: entry.upvotes)
        })
    }

    fun article(html: String): DiscoverArticle {
        val authors = props(html, "BlogAuthorsByline")?.optJSONArray("authors").objects()
            .mapNotNull { it.optJSONObject("author")?.let(::authorName) }.distinct().joinToString(", ")
        val votes = props(html, "UpvoteControl")?.optInt("upvotes", -1)?.takeIf { it >= 0 }
        val cover = metadata.find(html)?.groupValues?.get(1)?.let(WebSearchParser::decodeHtmlEntities)
        val title = headline.find(html)?.groupValues?.get(1)?.let(WebSearchParser::decodeHtmlEntities).orEmpty()
        val text = articleText(html, limit = 60_000)
        val preview = if (text.length > 5_000) text.take(5_000).trimEnd() + "…" else text
        return DiscoverArticle(preview, cover?.let(::imageUrl).orEmpty(), authors, votes, title,
            readingMinutes = readingTime(text))
    }

    fun preview(html: String): String = articleText(html, limit = 5_000)

    private fun readingTime(text: String): Int {
        val words = Regex("""\S+""").findAll(text).count()
        return ((words + 219) / 220).coerceAtLeast(1)
    }

    private fun articleText(html: String, limit: Int): String {
        val start = articleBody.find(html)?.range?.last?.plus(1) ?: error("Blog article body is unavailable")
        var depth = 1
        val end = divTag.findAll(html, start).firstOrNull { tag ->
            depth += if (tag.value.startsWith("</")) -1 else 1
            depth == 0
        }?.range?.first ?: error("Blog article did not finish loading")
        return PageReader.extractReadableText(ArticleBlocks.cleanBody(html.substring(start, end)), limit = limit)
            .takeIf(String::isNotBlank)
            ?: error("Blog article has no readable text")
    }

    fun imageUrl(raw: String): String? {
        val url = if (raw.startsWith('/')) BASE + raw else raw
        val uri = DiscoverFeeds.httpsLink(url)?.let(::URI) ?: return null
        if (uri.rawPath != uri.normalize().rawPath) return null
        val allowed = when (uri.host) {
            "huggingface.co" -> uri.rawPath.startsWith("/blog/assets/")
            "cdn-uploads.huggingface.co" -> uri.rawPath.startsWith("/production/uploads/")
            else -> false
        }
        return url.takeIf { allowed }
    }

    private fun props(html: String, component: String): JSONObject? {
        val payload = hydrated.findAll(html).firstOrNull { it.groupValues[1] == component }
            ?.groupValues?.get(2) ?: return null
        return runCatching { JSONObject(WebSearchParser.decodeHtmlEntities(payload)) }.getOrNull()
    }

    private fun authorName(info: JSONObject): String? =
        info.optString("fullname").ifBlank { info.optString("name") }.takeIf(String::isNotBlank)

    private fun JSONArray?.objects(): List<JSONObject> =
        (0 until (this?.length() ?: 0)).mapNotNull { index -> this?.optJSONObject(index) }
}
