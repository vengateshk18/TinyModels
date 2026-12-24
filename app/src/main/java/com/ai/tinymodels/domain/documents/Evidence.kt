package com.ai.tinymodels.domain.documents

import com.ai.tinymodels.domain.model.WebSearchResult
import java.net.URLDecoder
import java.net.URLEncoder

/** A document with everything needed to search it. */
class SearchableDocument(val id: String, val name: String, val parts: List<Part>) {
    class Part(val position: Int, val place: String?, val text: String, val vector: FloatArray?)
}

/** What the model gets to read for one question. [whole] means nothing was left out. */
data class Evidence(val passages: List<FoundPassage>, val whole: Boolean) {
    companion object {
        /** Phones read about 80 tokens a second, so more than this would mean waiting well over 20 seconds. */
        private const val MAX_TOKENS = 1_500

        /** Tokens a document may fill in a context of [context]. The rest is for the conversation and the reply. */
        fun budget(context: Int): Int = (context * .45).toInt().coerceAtMost(MAX_TOKENS)

        private const val MAX_PASSAGES = 12
        private const val MAX_SAMPLE = 24
        private const val FEW_WORDS = 5

        /** [budget] is in the units of [Passages.size]. */
        fun choose(question: String, vector: FloatArray?, documents: List<SearchableDocument>, budget: Int): Evidence {
            val all = documents.flatMap { document -> document.parts.map { document to it } }
            if (all.sumOf { Passages.size(it.second.text) } <= budget) return Evidence(all.map(::found), whole = true)

            if (!DocumentQuestion.wantsOverview(question)) {
                val ranked = PassageSearch.rank(question, vector, all.map { SearchPassage(it.second.text, it.second.vector) })
                    .take(MAX_PASSAGES).map(all::get)
                val fitting = fitting(ranked, budget)
                if (fitting.isNotEmpty()) return Evidence(fitting.map(::found), whole = false)
            }
            val usual = (all.sumOf { Passages.size(it.second.text) } / all.size.coerceAtLeast(1)).coerceAtLeast(1)
            val each = (budget / usual / documents.size.coerceAtLeast(1)).coerceIn(1, MAX_SAMPLE)
            val sample = documents.flatMap { document ->
                DocumentQuestion.spread(document.parts.size, each).map { document to document.parts[it] }
            }
            return Evidence(sample.map(::found), whole = false)
        }

        /** A question like "and for batteries?" only makes sense with the one before it. */
        fun searchText(question: String, previous: String?): String =
            if (previous.isNullOrBlank() || SearchWords.of(question).size > FEW_WORDS) question else "$previous $question"

        private fun fitting(ranked: List<Pair<SearchableDocument, SearchableDocument.Part>>, budget: Int) = buildList {
            var used = 0
            for (item in ranked) {
                val cost = Passages.size(item.second.text)
                if (used + cost > budget) continue
                used += cost
                add(item)
            }
        }

        private fun found(item: Pair<SearchableDocument, SearchableDocument.Part>) =
            FoundPassage(item.first.id, item.first.name, item.second.position, item.second.place, item.second.text)
    }
}

/**
 * Documents share the source list under a reply with web pages, and are saved with it. Their
 * address leads back to the passage.
 */
object DocumentSource {
    private const val SCHEME = "tinydoc://"

    data class Target(val documentId: String, val position: Int, val place: String?)

    fun of(passage: FoundPassage) = WebSearchResult(
        title = passage.documentName,
        url = "$SCHEME${passage.documentId}/${passage.position}?place=${URLEncoder.encode(passage.place.orEmpty(), "UTF-8")}",
        snippet = passage.text
    )

    fun target(url: String): Target? {
        if (!url.startsWith(SCHEME)) return null
        val path = url.removePrefix(SCHEME).substringBefore('?').split('/')
        return Target(
            documentId = path.getOrNull(0) ?: return null,
            position = path.getOrNull(1)?.toIntOrNull() ?: return null,
            place = URLDecoder.decode(url.substringAfter("place=", ""), "UTF-8").ifEmpty { null }
        )
    }
}

val WebSearchResult.isDocument: Boolean get() = DocumentSource.target(url) != null
