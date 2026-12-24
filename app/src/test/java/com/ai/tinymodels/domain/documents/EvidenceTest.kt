package com.ai.tinymodels.domain.documents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EvidenceTest {
    private fun document(id: String, vararg texts: String, vectors: Boolean = false) = SearchableDocument(
        id, "$id.txt", texts.mapIndexed { index, text -> SearchableDocument.Part(index, "page:${index + 1}", text, if (vectors) floatArrayOf(1f, 0f) else null) }
    )
    private val filler = Array(80) { "Paragraph $it about gardens and trees. ".repeat(6) }

    @Test
    fun `a document never takes so much that the answer starts late`() {
        assertEquals(921, Evidence.budget(2_048))
        assertEquals(1_500, Evidence.budget(32_768))
    }

    @Test
    fun `a small document goes in complete and in order`() {
        val evidence = Evidence.choose("What is the price?", null, listOf(document("a", "First.", "Price 3.", "Last.")), 500)
        assertTrue(evidence.whole)
        assertEquals(listOf(0, 1, 2), evidence.passages.map { it.position })
    }

    @Test
    fun `a big document is searched and the best passages come first`() {
        val texts = filler.copyOf().also { it[57] = "The access code for the vault is 4711." }
        val evidence = Evidence.choose("What is the vault access code?", null, listOf(document("a", *texts)), 900)
        assertFalse(evidence.whole)
        assertEquals(57, evidence.passages.first().position)
        assertTrue(evidence.passages.sumOf { Passages.size(it.text) } <= 900)
    }

    @Test
    fun `a summary question samples from start to end of every document`() {
        val evidence = Evidence.choose("Summarize these files", null, listOf(document("a", *filler), document("b", *filler)), 1_000)
        assertEquals(setOf("a", "b"), evidence.passages.map { it.documentId }.toSet())
        val first = evidence.passages.filter { it.documentId == "a" }.map { it.position }
        assertEquals(first.sorted(), first)
        assertEquals(0, first.first())
        assertEquals(79, first.last())
    }

    @Test
    fun `a question nothing matches still shows how the document begins`() {
        val evidence = Evidence.choose("zzz qqq", null, listOf(document("a", *filler)), 600)
        assertEquals(0, evidence.passages.first().position)
    }

    @Test
    fun `a short follow-up is searched together with the question before it`() {
        assertEquals("How long is the warranty? and for batteries?", Evidence.searchText("and for batteries?", "How long is the warranty?"))
        assertEquals("What does the warranty for the battery pack cover exactly?",
            Evidence.searchText("What does the warranty for the battery pack cover exactly?", "Hello"))
        assertEquals("Hi there", Evidence.searchText("Hi there", null))
    }

    @Test
    fun `sources point back to their passage and survive a round trip`() {
        val passage = FoundPassage("id-1", "Annual report (final).pdf", 12, "page:3", "Profit grew.")
        val source = DocumentSource.of(passage)
        assertEquals("Annual report (final).pdf", source.title)
        assertTrue(source.isDocument)
        assertEquals(DocumentSource.Target("id-1", 12, "page:3"), DocumentSource.target(source.url))
        assertEquals(null, DocumentSource.target("https://example.com/doc"))
        assertEquals("sheet:Q1 & Q2/ä", DocumentSource.target(DocumentSource.of(passage.copy(place = "sheet:Q1 & Q2/ä")).url)?.place)
    }
}
