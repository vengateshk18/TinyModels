package com.ai.tinymodels.feature.discover

import androidx.compose.ui.graphics.Color
import androidx.compose.material3.ColorScheme
import com.ai.tinymodels.data.discover.ArticleBlock
import com.ai.tinymodels.data.discover.DiscoverEntry

/** Small, pure rules behind the paper page and the blog page. */

/** How the pages are laid out: one column, a side pane, one wide column, or both side panes. */
internal enum class ReaderPanes { PHONE, TWO, TABLET, THREE }

internal fun readerPanes(widthDp: Float, heightDp: Float): ReaderPanes = when {
    widthDp > heightDp && widthDp >= 1000f -> ReaderPanes.THREE
    widthDp > heightDp && widthDp >= 600f -> ReaderPanes.TWO
    widthDp >= 600f -> ReaderPanes.TABLET
    else -> ReaderPanes.PHONE
}

/** The text without what the page shows itself or what belongs to the website: the title and its counter of people. */
internal fun articleText(blocks: List<ArticleBlock>, title: String): List<ArticleBlock> =
    blocks.dropWhile { it is ArticleBlock.Heading && it.text.equals(title, ignoreCase = true) || it is ArticleBlock.Bullet && COUNTER.matches(it.text) }.ifEmpty { blocks }

private val COUNTER = Regex("""\+\d+""")

/** A heading of the article and the block it is. */
internal data class ArticlePart(val title: String, val block: Int)

/** What the article is made of, or nothing when it has no parts to choose from. */
internal fun articleParts(blocks: List<ArticleBlock>, title: String): List<ArticlePart> =
    blocks.withIndex().mapNotNull { (index, block) ->
        (block as? ArticleBlock.Heading)?.takeIf { it.level <= 3 && !it.text.equals(title, ignoreCase = true) }?.let { ArticlePart(it.text, index) }
    }.takeIf { it.size > 1 }.orEmpty()

/** The part that holds [block], or null before the first one. */
internal fun currentPart(parts: List<ArticlePart>, block: Int): Int? = parts.indexOfLast { it.block <= block }.takeIf { it >= 0 }

/** The heading an advert may stand before: a natural break in the middle of a longer post. */
internal fun articleAdBlock(blocks: List<ArticleBlock>): Int? {
    if (blocks.size < 16) return null
    return ((blocks.size * .4f).toInt()..(blocks.size * .8f).toInt()).firstOrNull { blocks[it] is ArticleBlock.Heading }
}

/** Other entries of the same list, those about the same subjects first. */
internal fun moreToRead(entries: List<DiscoverEntry>, current: DiscoverEntry, count: Int): List<DiscoverEntry> =
    entries.filter { it.id != current.id }.sortedByDescending { entry -> entry.tags.count { it in current.tags } }.take(count)

/** Without the line breaks of the source, which are in the wrong places on any other width. */
internal fun unwrapped(text: String): String =
    text.trim().split(Regex("\\n\\s*\\n")).joinToString("\n\n") { it.replace(Regex("\\s*\\n\\s*"), " ") }

internal fun initials(name: String): String =
    name.trim().split(Regex("\\s+")).filter(String::isNotEmpty).let { if (it.size > 2) listOf(it.first(), it.last()) else it }
        .joinToString("") { it.substring(0, it.offsetByCodePoints(0, 1)) }.uppercase()

/** The colour of the page while reading. */
internal enum class ReaderPage { APP, PAPER, NIGHT }

internal fun readerColors(base: ColorScheme, page: ReaderPage): ColorScheme = when (page) {
    ReaderPage.APP -> base
    ReaderPage.PAPER -> base.copy(
        primary = Color(0xFF7A4B12), onPrimary = Color.White, primaryContainer = Color(0xFFF0DDB8), onPrimaryContainer = Color(0xFF4A3410),
        secondaryContainer = Color(0xFFEBDDBF), onSecondaryContainer = Color(0xFF463713), tertiary = Color(0xFF9A5B1E),
        background = PAPER, onBackground = PAPER_INK, surface = PAPER, onSurface = PAPER_INK, onSurfaceVariant = Color(0xFF675439),
        surfaceContainerLow = Color(0xFFF3E8D2), surfaceContainer = Color(0xFFF1E5CC), surfaceContainerHigh = Color(0xFFECDFC4),
        surfaceContainerHighest = Color(0xFFE8D9BB), outline = Color(0xFF8D7A5C), outlineVariant = Color(0xFFD9C8A6)
    )
    ReaderPage.NIGHT -> base.copy(
        primary = Color(0xFFC9BCF5), onPrimary = Color(0xFF2B2150), primaryContainer = Color(0xFF332B4F), onPrimaryContainer = Color(0xFFE8E0FF),
        secondaryContainer = Color(0xFF23403A), onSecondaryContainer = Color(0xFFBFEBDF), tertiary = Color(0xFFE7B979),
        background = NIGHT, onBackground = NIGHT_INK, surface = NIGHT, onSurface = NIGHT_INK, onSurfaceVariant = Color(0xFFA9A4B5),
        surfaceContainerLow = Color(0xFF17161B), surfaceContainer = Color(0xFF1C1B21), surfaceContainerHigh = Color(0xFF24232A),
        surfaceContainerHighest = Color(0xFF2C2B33), outline = Color(0xFF8A8596), outlineVariant = Color(0xFF3D3B45),
        inverseSurface = Color(0xFFE5E1EC), inverseOnSurface = Color(0xFF1C1B21), inversePrimary = Color(0xFF5E4FA2)
    )
}

private val PAPER = Color(0xFFF9F1E0)
private val PAPER_INK = Color(0xFF3A2D18)
private val NIGHT = Color(0xFF0F0E12)
private val NIGHT_INK = Color(0xFFDAD6E3)

/** False for the reader's own settings and for progress, which stand beside the articles in one file. */
internal fun isArticleKey(key: String): Boolean = !key.startsWith('#') && !key.endsWith("#progress")
