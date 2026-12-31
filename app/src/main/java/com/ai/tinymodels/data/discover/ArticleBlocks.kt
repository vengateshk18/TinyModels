package com.ai.tinymodels.data.discover

import com.ai.tinymodels.core.network.WebSearchParser
import org.json.JSONArray
import org.json.JSONObject

/** One readable piece of a blog post, kept small enough to cache and render offline. */
internal sealed interface ArticleBlock {
    data class Heading(val level: Int, val text: String) : ArticleBlock
    data class Paragraph(val text: String) : ArticleBlock
    /** A list item; [number] is its position in an ordered list, or null for bullets. */
    data class Bullet(val text: String, val number: Int?) : ArticleBlock
    data class Code(val text: String) : ArticleBlock
    data class Quote(val text: String) : ArticleBlock
    data class Image(val url: String, val caption: String) : ArticleBlock
}

/** Turns a Hugging Face blog page into ordered [ArticleBlock]s without a DOM library. */
internal object ArticleBlocks {
    private const val MAX_BLOCKS = 600
    private const val MAX_CHARACTERS = 160_000
    private const val WORDS_PER_MINUTE = 220

    // Older posts mark the body hf-sanitized; current posts use blog-content.
    private val articleBody = Regex("""<div\b[^>]*class="(?:[^"]*\s)?(?:hf-sanitized|blog-content)(?:\s[^"]*)?"[^>]*>""", RegexOption.IGNORE_CASE)
    private val divTag = Regex("""</?div\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val deadWeight = Regex("""<(script|style|svg|noscript|template)\b.*?</\1\s*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val comment = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
    private val token = Regex(
        """<(h[1-6]|p|pre|blockquote|li|figcaption)\b[^>]*>(.*?)</\1\s*>|<(ol|ul)\b[^>]*>|</(ol|ul)\s*>|<img\b([^>]*)>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val sideNavigation = Regex("""<div\b[^>]*data-target="SideNavigation"[^>]*>""", RegexOption.IGNORE_CASE)
    private val noisyAttributes = Regex("""\s(?:class|style|data-props)\s*=\s*"[^"]*"""", RegexOption.IGNORE_CASE)
    private val source = Regex("""\bsrc\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
    private val alt = Regex("""\balt\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
    private val lineBreak = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val anyTag = Regex("""<[^>]*>""", RegexOption.DOT_MATCHES_ALL)
    private val spaces = Regex("""\s+""")
    private val words = Regex("""\S+""")

    fun parse(html: String): List<ArticleBlock> {
        val body = body(html) ?: return emptyList()
        val clean = cleanBody(body).replace(comment, " ").replace(deadWeight, " ")
        val blocks = mutableListOf<ArticleBlock>()
        // Each open list remembers whether it is numbered and its next number.
        val lists = ArrayDeque<IntArray>()
        var characters = 0
        for (match in token.findAll(clean)) {
            if (blocks.size >= MAX_BLOCKS || characters >= MAX_CHARACTERS) break
            val tag = match.groupValues[1].lowercase()
            val block: ArticleBlock? = when {
                match.groupValues[3].isNotEmpty() -> {
                    lists.addLast(intArrayOf(if (match.groupValues[3].equals("ol", true)) 1 else 0, 1))
                    null
                }
                match.groupValues[4].isNotEmpty() -> {
                    lists.removeLastOrNull()
                    null
                }
                match.value.startsWith("<img", ignoreCase = true) -> image(match.groupValues[5])
                tag.startsWith("h") -> text(match.groupValues[2])?.let { ArticleBlock.Heading(tag[1] - '0', it) }
                tag == "p" || tag == "figcaption" -> paragraphOrImage(match.groupValues[2])
                tag == "pre" -> code(match.groupValues[2])?.let(ArticleBlock::Code)
                tag == "blockquote" -> text(match.groupValues[2])?.let(ArticleBlock::Quote)
                tag == "li" -> text(match.groupValues[2])?.let { item ->
                    val list = lists.lastOrNull()
                    val number = if (list != null && list[0] == 1) list[1]++ else null
                    ArticleBlock.Bullet(item, number)
                }
                else -> null
            }
            if (block != null) {
                blocks += block
                characters += block.length
            }
        }
        return blocks
    }

    /** Minutes needed to read from block [from] to the end. */
    fun minutesLeft(blocks: List<ArticleBlock>, from: Int): Int {
        val count = blocks.drop(from.coerceAtLeast(0)).sumOf { block ->
            when (block) {
                is ArticleBlock.Image -> 0
                else -> words.findAll(block.text).count()
            }
        }
        return (count + WORDS_PER_MINUTE - 1) / WORDS_PER_MINUTE
    }

    /** The article as Markdown, for asking questions about it. */
    fun toText(title: String, blocks: List<ArticleBlock>): String {
        val body = blocks.dropWhile { it is ArticleBlock.Heading && it.text.equals(title, ignoreCase = true) }.map { block ->
            when (block) {
                is ArticleBlock.Heading -> "#".repeat(block.level) + " " + block.text
                is ArticleBlock.Paragraph -> block.text
                is ArticleBlock.Bullet -> (if (block.number == null) "- " else "${block.number}. ") + block.text
                is ArticleBlock.Code -> "```\n${block.text}\n```"
                is ArticleBlock.Quote -> "> ${block.text}"
                is ArticleBlock.Image -> block.caption
            }
        }
        return (listOf("# $title") + body).filter(String::isNotBlank).joinToString("\n\n")
    }

    fun encode(blocks: List<ArticleBlock>): String = JSONArray().apply {
        blocks.forEach { block ->
            put(when (block) {
                is ArticleBlock.Heading -> JSONObject().put("t", "h").put("l", block.level).put("x", block.text)
                is ArticleBlock.Paragraph -> JSONObject().put("t", "p").put("x", block.text)
                is ArticleBlock.Bullet -> JSONObject().put("t", "li").put("x", block.text).put("n", block.number ?: 0)
                is ArticleBlock.Code -> JSONObject().put("t", "code").put("x", block.text)
                is ArticleBlock.Quote -> JSONObject().put("t", "q").put("x", block.text)
                is ArticleBlock.Image -> JSONObject().put("t", "img").put("u", block.url).put("x", block.caption)
            })
        }
    }.toString()

    fun decode(text: String): List<ArticleBlock> {
        val array = JSONArray(text)
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val value = item.optString("x")
            when (item.optString("t")) {
                "h" -> ArticleBlock.Heading(item.optInt("l", 2).coerceIn(1, 6), value)
                "p" -> ArticleBlock.Paragraph(value)
                "li" -> ArticleBlock.Bullet(value, item.optInt("n").takeIf { it > 0 })
                "code" -> ArticleBlock.Code(value)
                "q" -> ArticleBlock.Quote(value)
                "img" -> DiscoverBlog.imageUrl(item.optString("u"))?.let { ArticleBlock.Image(it, value) }
                else -> null
            }
        }
    }

    private val ArticleBlock.text: String get() = when (this) {
        is ArticleBlock.Heading -> text
        is ArticleBlock.Paragraph -> text
        is ArticleBlock.Bullet -> text
        is ArticleBlock.Code -> text
        is ArticleBlock.Quote -> text
        is ArticleBlock.Image -> caption
    }

    private val ArticleBlock.length: Int get() = text.length

    /**
     * Removes attribute values that can contain a raw '>' (Tailwind classes such as `[&>a]:hidden`)
     * and the page's side navigation, so tag matching only sees article content.
     */
    fun cleanBody(html: String): String {
        var text = html
        while (true) {
            val start = sideNavigation.find(text)?.range?.first ?: break
            var depth = 0
            val end = divTag.findAll(text, start).firstOrNull { tag ->
                depth += if (tag.value.startsWith("</")) -1 else 1
                depth == 0
            }?.range?.last ?: break
            text = text.removeRange(start, end + 1)
        }
        return text.replace(noisyAttributes, "")
    }

    private fun body(html: String): String? {
        val start = articleBody.find(html)?.range?.last?.plus(1) ?: return null
        var depth = 1
        val end = divTag.findAll(html, start).firstOrNull { tag ->
            depth += if (tag.value.startsWith("</")) -1 else 1
            depth == 0
        }?.range?.first ?: html.length
        return html.substring(start, end)
    }

    /** A paragraph that only wraps an image is the image itself. */
    private fun paragraphOrImage(inner: String): ArticleBlock? {
        val stripped = text(inner)
        if (stripped == null) {
            return Regex("""<img\b([^>]*)>""", RegexOption.IGNORE_CASE).find(inner)?.let { image(it.groupValues[1]) }
        }
        return ArticleBlock.Paragraph(stripped)
    }

    private fun image(attributes: String): ArticleBlock? {
        val url = source.find(attributes)?.groupValues?.get(1)?.let(WebSearchParser::decodeHtmlEntities) ?: return null
        val safe = DiscoverBlog.imageUrl(url) ?: return null
        val caption = alt.find(attributes)?.groupValues?.get(1)?.let(WebSearchParser::decodeHtmlEntities)?.trim().orEmpty()
        return ArticleBlock.Image(safe, caption)
    }

    private fun text(inner: String): String? =
        WebSearchParser.decodeHtmlEntities(inner.replace(lineBreak, " ").replace(anyTag, " "))
            .replace(spaces, " ").trim().takeIf(String::isNotEmpty)

    private fun code(inner: String): String? =
        WebSearchParser.decodeHtmlEntities(inner.replace(lineBreak, "\n").replace(anyTag, ""))
            .trimEnd().trimStart('\n').takeIf(String::isNotBlank)
}
