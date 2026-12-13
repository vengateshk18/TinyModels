package com.ai.tinymodels.data.discover

import com.ai.tinymodels.domain.model.ModelFilePolicy
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import java.io.StringReader
import java.net.URI
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import javax.xml.parsers.DocumentBuilderFactory
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import org.xml.sax.InputSource

internal enum class DiscoverFeed {
    PAPERS, BLOG;

    companion object {
        fun restore(value: String?): DiscoverFeed = entries.firstOrNull { it.name == value } ?: PAPERS
    }
}

internal sealed interface PaperEdition {
    data object Latest : PaperEdition
    data object Trending : PaperEdition
    data class OnDate(val date: LocalDate) : PaperEdition

    val key: String
        get() = when (this) {
            Latest -> "latest"
            Trending -> "trending"
            is OnDate -> date.toString()
        }

    fun query(page: Int, pageSize: Int): String = "limit=$pageSize&p=$page" + when (this) {
        Latest -> ""
        Trending -> "&sort=trending"
        is OnDate -> "&date=$date"
    }

    companion object {
        fun restore(key: String?): PaperEdition = when (key) {
            "trending" -> Trending
            null, "latest" -> Latest
            else -> runCatching { OnDate(LocalDate.parse(key)) }.getOrDefault(Latest)
        }
    }
}

internal data class DiscoverEntry(
    val id: String,
    val title: String,
    val date: String,
    val summary: String = "",
    val authors: String = "",
    val thumbnail: String = "",
    val takeaway: String = "",
    val takeawayModel: String = "",
    val upvotes: Int? = null,
    val projectPage: String? = null,
    val githubRepo: String? = null,
    val tags: List<String> = emptyList(),
    val community: Boolean = false,
    val changelog: Boolean = false,
    val organization: String = "",
    val submittedAt: String = "",
    val comments: Int? = null,
    val githubStars: Int? = null,
    val hasMedia: Boolean = false,
    val readingMinutes: Int? = null
) {
    fun url(feed: DiscoverFeed) = when (feed) {
        DiscoverFeed.PAPERS -> "https://huggingface.co/papers/$id"
        DiscoverFeed.BLOG -> "https://huggingface.co/blog/$id"
    }

    fun mergeWith(incoming: DiscoverEntry): DiscoverEntry = incoming.copy(
        title = incoming.title.ifBlank { title },
        date = incoming.date.ifBlank { date },
        summary = incoming.summary.ifBlank { summary },
        authors = incoming.authors.ifBlank { authors },
        thumbnail = incoming.thumbnail.ifBlank { thumbnail },
        takeaway = incoming.takeaway.ifBlank { takeaway },
        takeawayModel = if (incoming.takeaway.isBlank()) takeawayModel
            else incoming.takeawayModel.ifBlank { takeawayModel.takeIf { takeaway == incoming.takeaway }.orEmpty() },
        upvotes = incoming.upvotes ?: upvotes,
        projectPage = incoming.projectPage ?: projectPage,
        githubRepo = incoming.githubRepo ?: githubRepo,
        tags = incoming.tags.ifEmpty { tags },
        organization = incoming.organization.ifBlank { organization },
        submittedAt = incoming.submittedAt.ifBlank { submittedAt },
        comments = incoming.comments ?: comments,
        githubStars = incoming.githubStars ?: githubStars,
        hasMedia = incoming.hasMedia || hasMedia,
        readingMinutes = incoming.readingMinutes ?: readingMinutes
    )

    val onDevice: Boolean get() = DiscoverFeeds.isOnDevice("$title $summary")
    val arxivUrl: String get() = "https://arxiv.org/abs/$id"
    val pdfUrl: String get() = "https://arxiv.org/pdf/$id"
}

internal data class DiscoverPage(val entries: List<DiscoverEntry>, val next: Int? = null, val updatedAt: Long = 0)

internal data class PaperResources(
    val entry: DiscoverEntry,
    val models: List<String>,
    val datasets: List<String>,
    val spaces: List<String>,
    val totalModels: Int = models.size,
    val totalDatasets: Int = datasets.size,
    val totalSpaces: Int = spaces.size
)

internal object DiscoverFeeds {
    private const val PAPER_ID = """\d{4}\.\d{4,5}(?:v\d+)?"""
    private val paperId = Regex(PAPER_ID)
    private val repoId = Regex("""[\w.-]+/[\w.-]+""")
    private val blogPath = Regex("""/blog/([\w.-]+(?:/[\w.-]+)?)""")
    private val relevant = Regex(
        """\b(on[- ]device|mobile inference|edge ai|quantiz\w*|gguf|llama\.cpp|small language models?|slms?)\b""",
        RegexOption.IGNORE_CASE
    )

    fun isRepoId(value: String): Boolean = repoId.matches(value) &&
        value.split('/').none { it == "." || it == ".." }

    fun blogId(path: String): String? = blogPath.matchEntire(path)?.groupValues?.get(1)
        ?.takeIf { it.split('/').none { part -> part == "." || part == ".." } }

    fun isPaperId(value: String): Boolean = paperId.matches(value)

    fun isOnDevice(text: String): Boolean = relevant.containsMatchIn(text)

    fun papers(body: String, page: Int, pageSize: Int, prioritizeOnDevice: Boolean = true): DiscoverPage {
        val items = JSONArray(body)
        val entries = (0 until items.length()).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            val paper = item.optJSONObject("paper") ?: return@mapNotNull null
            paperEntry(paper, item.text("thumbnail"), item)
        }.distinctBy(DiscoverEntry::id)
        if (items.length() > 0 && entries.isEmpty()) error("Invalid Daily Papers response")
        val ordered = if (prioritizeOnDevice) entries.sortedByDescending(DiscoverEntry::onDevice) else entries
        return DiscoverPage(ordered, (page + 1).takeIf { items.length() >= pageSize })
    }

    fun paperResources(body: String, fallbackThumbnail: String): PaperResources {
        val paper = JSONObject(body)
        val models = paper.repoIds("linkedModels")
        val datasets = paper.repoIds("linkedDatasets")
        val spaces = paper.repoIds("linkedSpaces")
        return PaperResources(requireNotNull(paperEntry(paper, fallbackThumbnail)), models, datasets, spaces,
            totalModels = maxOf(paper.optInt("numTotalModels"), models.size),
            totalDatasets = maxOf(paper.optInt("numTotalDatasets"), datasets.size),
            totalSpaces = maxOf(paper.optInt("numTotalSpaces"), spaces.size))
    }

    private fun paperEntry(paper: JSONObject, thumbnail: String, item: JSONObject = paper): DiscoverEntry? {
        val id = paper.text("id")
        val title = paper.text("title")
        if (!isPaperId(id) || title.isBlank()) return null
        val authors = paper.optJSONArray("authors")
        val names = (0 until (authors?.length() ?: 0)).mapNotNull { index ->
            authors?.optJSONObject(index)?.text("name")?.takeIf(String::isNotBlank)
        }.joinToString(", ")
        return DiscoverEntry(id, title, paper.text("publishedAt"), paper.text("summary"), names,
            thumbnail = thumbnail.takeIf(::isPaperThumbnail).orEmpty(),
            takeaway = paper.text("ai_summary"), takeawayModel = paper.text("ai_summary_model"),
            upvotes = paper.optInt("upvotes", -1).takeIf { it >= 0 },
            projectPage = httpsLink(paper.text("projectPage")),
            githubRepo = httpsLink(paper.text("githubRepo"))?.takeIf { URI(it).host.equals("github.com", ignoreCase = true) },
            tags = paper.optJSONArray("ai_keywords")?.let { keywords ->
                (0 until keywords.length()).mapNotNull {
                    (keywords.opt(it) as? String)?.trim()?.takeIf(String::isNotBlank)
                }.distinct()
            }.orEmpty(),
            organization = (item.optJSONObject("organization") ?: paper.optJSONObject("organization"))?.let {
                it.text("fullname").ifBlank { it.text("name") }
            }.orEmpty(),
            submittedAt = paper.text("submittedOnDailyAt"),
            comments = item.count("numComments") ?: paper.count("numComments"),
            githubStars = paper.count("githubStars"),
            hasMedia = (item.optJSONArray("mediaUrls")?.length() ?: 0) > 0 ||
                (paper.optJSONArray("mediaUrls")?.length() ?: 0) > 0
        )
    }

    private fun JSONObject.repoIds(key: String): List<String> {
        val entries = optJSONArray(key) ?: return emptyList()
        return (0 until entries.length()).mapNotNull { index ->
            entries.optJSONObject(index)?.text("id")?.takeIf(::isRepoId)
        }.distinct()
    }

    fun httpsLink(value: String): String? {
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        return value.takeIf { uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null && uri.port == -1 }
    }

    fun isPaperThumbnail(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        return uri.scheme == "https" && uri.host == "cdn-thumbnails.huggingface.co" &&
            uri.userInfo == null && uri.port == -1 &&
            uri.rawPath.matches(Regex("/social-thumbnails/papers/$PAPER_ID\\.(?:png|jpg|jpeg|webp)"))
    }

    fun blog(body: String): DiscoverPage {
        require(!body.contains(Regex("<!DOCTYPE|<!ENTITY", RegexOption.IGNORE_CASE)))
        val builder = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
        val channel = builder.parse(InputSource(StringReader(body))).documentElement
        require(channel.tagName == "rss" && channel.getElementsByTagName("channel").length == 1)
        val items = channel.getElementsByTagName("item")
        val entries = buildList {
            for (index in 0 until items.length) {
                val item = items.item(index) as Element
                val title = item.value("title")
                val url = runCatching { URI(item.value("link")) }.getOrNull() ?: continue
                if (url.scheme != "https" || url.host != "huggingface.co" || url.userInfo != null || url.port != -1) continue
                val slug = blogId(url.rawPath) ?: continue
                if (title.isBlank()) continue
                val date = runCatching {
                    ZonedDateTime.parse(item.value("pubDate"), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toString()
                }.getOrDefault("")
                add(DiscoverEntry(slug, title, date))
            }
        }.distinctBy(DiscoverEntry::id)
        if (items.length > 0 && entries.isEmpty()) error("Invalid Hugging Face Blog response")
        return DiscoverPage(entries)
    }

    fun compatibleModels(body: String): List<String> {
        val items = JSONArray(body)
        return buildList {
            for (index in 0 until items.length()) {
                val model = items.optJSONObject(index) ?: continue
                val id = model.text("id")
                val siblings = model.optJSONArray("siblings") ?: continue
                if (isRepoId(id) && !model.optBoolean("disabled") && (0 until siblings.length()).any { i ->
                    val name = siblings.optJSONObject(i)?.text("rfilename").orEmpty()
                    ModelFilePolicy.isRunnable(name) && !name.isVisionProjectorFile()
                }) add(id)
            }
        }.distinct().take(8)
    }

    private fun JSONObject.count(key: String): Int? = optInt(key, -1).takeIf { it >= 0 }

    private fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key).trim()
    private fun Element.value(tag: String): String = getElementsByTagName(tag).item(0)?.textContent?.trim().orEmpty()
}
