package com.ai.tinymodels.data.documents

import com.ai.tinymodels.domain.documents.DocumentFormat
import com.ai.tinymodels.domain.documents.DocumentProblem
import com.ai.tinymodels.domain.documents.DocumentSection
import com.ai.tinymodels.domain.documents.UnreadableDocument
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DocumentReadersTest {
    @get:Rule val folder = TemporaryFolder()

    private fun zip(vararg entries: Pair<String, String>): File = folder.newFile().also { file ->
        ZipOutputStream(file.outputStream()).use { out ->
            entries.forEach { (name, text) ->
                out.putNextEntry(ZipEntry(name))
                out.write(text.toByteArray())
                out.closeEntry()
            }
        }
    }

    private fun text(bytes: ByteArray) = folder.newFile().apply { writeBytes(bytes) }
    private fun text(value: String) = text(value.toByteArray())
    private fun read(format: DocumentFormat, file: File): List<DocumentSection> = DocumentReaders.read(format, file)
    private fun problem(format: DocumentFormat, file: File): DocumentProblem = try {
        read(format, file)
        fail("expected a problem")
        error("unreachable")
    } catch (failure: UnreadableDocument) {
        failure.problem
    }

    @Test
    fun `formats are recognised by name first and then by type`() {
        assertEquals(DocumentFormat.WORD, DocumentFormat.of("Report.DOCX", null))
        assertEquals(DocumentFormat.EXCEL, DocumentFormat.of("a.b.xlsx", "application/octet-stream"))
        assertEquals(DocumentFormat.MARKDOWN, DocumentFormat.of("README.md", "text/plain"))
        assertEquals(DocumentFormat.PDF, DocumentFormat.of("scan", "application/pdf"))
        assertEquals(DocumentFormat.TEXT, DocumentFormat.of("notes", "text/plain"))
        assertEquals(DocumentFormat.TEXT, DocumentFormat.of("main.kt", null))
        assertEquals(DocumentFormat.CSV, DocumentFormat.of("export.tsv", null))
        assertNull(DocumentFormat.of("photo.jpg", "image/jpeg"))
        assertNull(DocumentFormat.of("old.doc", "application/msword"))
    }

    @Test
    fun `plain text keeps its letters in any common encoding`() {
        assertEquals("Grüße, தமிழ்", read(DocumentFormat.TEXT, text("\uFEFFGrüße, தமிழ்")).single().text)
        assertEquals("Grüße", read(DocumentFormat.TEXT, text("Grüße".toByteArray(Charsets.ISO_8859_1))).single().text)
        val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "日本語".toByteArray(Charsets.UTF_16LE)
        assertEquals("日本語", read(DocumentFormat.TEXT, text(utf16)).single().text)
    }

    @Test
    fun `binary data and empty files give a reason instead of rubbish`() {
        assertEquals(DocumentProblem.NOT_TEXT, problem(DocumentFormat.TEXT, text(ByteArray(400) { (it % 7).toByte() })))
        assertEquals(DocumentProblem.EMPTY, problem(DocumentFormat.TEXT, text("  \n\n ")))
        assertEquals(DocumentProblem.DAMAGED, problem(DocumentFormat.WORD, text("this is not a zip")))
        assertEquals(DocumentProblem.DAMAGED, problem(DocumentFormat.WORD, zip("other.xml" to "<a/>")))
    }

    @Test
    fun `an encrypted office file is named as protected`() {
        val ole = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())
        assertEquals(DocumentProblem.PROTECTED, problem(DocumentFormat.EXCEL, text(ole + ByteArray(600))))
    }

    @Test
    fun `markdown headings become places`() {
        val sections = read(DocumentFormat.MARKDOWN, text("Intro line\n\n# Setup\nInstall it.\n\n## Phone\nTap *Add*.\n```\n# not a heading\n```"))
        assertEquals(listOf(null, "part:Setup", "part:Phone"), sections.map { it.place })
        assertEquals("Install it.", sections[1].text)
        assertTrue(sections[2].text.contains("# not a heading"))
    }

    @Test
    fun `csv rows carry their column names and quoted cells stay whole`() {
        val sections = read(DocumentFormat.CSV, text("Name;Price;Note\nTea;2,50;\"hot; green\"\nMug;8;\"says \"\"hi\"\"\nand more\"\n"))
        assertEquals("Name: Tea; Price: 2,50; Note: hot; green\nName: Mug; Price: 8; Note: says \"hi\" and more", sections.single().text)
        assertTrue(sections.single().rows)
    }

    @Test
    fun `a csv file without a header row is still readable`() {
        assertEquals("1; 2\n3; 4", read(DocumentFormat.CSV, text("1,2\n3,4\n")).single().text)
    }

    @Test
    fun `word text keeps paragraphs, tables, tabs and headings`() {
        val body = """<?xml version="1.0"?><w:document xmlns:w="w" xmlns:mc="mc"><w:body>
            <w:p><w:r><w:t>Hel</w:t></w:r><w:r><w:t>lo &amp; welcome</w:t></w:r></w:p>
            <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Costs</w:t></w:r></w:p>
            <w:p><w:r><w:t xml:space="preserve">One </w:t><w:tab/><w:t>two</w:t><w:br/><w:t>three</w:t><w:delText>gone</w:delText></w:r></w:p>
            <w:tbl><w:tr><w:tc><w:p><w:r><w:t>Item</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>Price</w:t></w:r></w:p></w:tc></w:tr>
            <w:tr><w:tc><w:p><w:r><w:t>Tea</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>3</w:t></w:r></w:p></w:tc></w:tr></w:tbl>
            <mc:AlternateContent><mc:Choice><w:p><w:r><w:t>Box</w:t></w:r></w:p></mc:Choice><mc:Fallback><w:p><w:r><w:t>Box</w:t></w:r></w:p></mc:Fallback></mc:AlternateContent>
            </w:body></w:document>"""
        val notes = """<w:footnotes xmlns:w="w"><w:footnote><w:p><w:r><w:t>See page 9.</w:t></w:r></w:p></w:footnote></w:footnotes>"""
        val sections = read(DocumentFormat.WORD, zip("word/document.xml" to body, "word/footnotes.xml" to notes))
        assertEquals("Hello & welcome", sections[0].text)
        assertEquals("part:Costs", sections[1].place)
        assertEquals("One \ttwo\nthree\nItem | Price\nTea | 3\nBox", sections[1].text)
        assertEquals("See page 9.", sections[2].text)
    }

    @Test
    fun `excel sheets are named and shared text, dates and numbers are readable`() {
        val file = zip(
            "xl/workbook.xml" to """<workbook xmlns:r="r"><sheets><sheet name="Sales 2026" r:id="rId2"/><sheet name="Empty" r:id="rId3"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<Relationships><Relationship Id="rId2" Target="worksheets/sheet7.xml"/><Relationship Id="rId3" Target="/xl/worksheets/sheet8.xml"/></Relationships>""",
            "xl/sharedStrings.xml" to """<sst><si><t>Day</t></si><si><r><t>To</t></r><r><t>tal</t></r><rPh><t>x</t></rPh></si><si><t>Done</t></si></sst>""",
            "xl/styles.xml" to """<styleSheet><numFmts><numFmt numFmtId="170" formatCode="dd/mm/yyyy"/></numFmts><cellXfs><xf numFmtId="0"/><xf numFmtId="14"/><xf numFmtId="170"/></cellXfs></styleSheet>""",
            "xl/worksheets/sheet7.xml" to """<worksheet><sheetData>
                <row r="1"><c r="A1" t="s"><v>0</v></c><c r="C1" t="s"><v>1</v></c><c r="D1" t="s"><v>2</v></c></row>
                <row r="2"><c r="A2" s="1"><v>46380</v></c><c r="C2"><v>0.30000000000000004</v></c><c r="D2" t="b"><v>1</v></c></row>
                <row r="3"><c r="A3" s="2"><v>46381.5</v></c><c r="C3"><f>1+1</f><v>1250</v></c><c r="D3" t="inlineStr"><is><t>late</t></is></c></row>
                </sheetData></worksheet>""",
            "xl/worksheets/sheet8.xml" to "<worksheet><sheetData/></worksheet>",
        )
        val sheet = read(DocumentFormat.EXCEL, file).single()
        assertEquals("sheet:Sales 2026", sheet.place)
        assertEquals("Day: 2026-12-24; Total: 0.3; Done: TRUE\nDay: 2026-12-25 12:00; Total: 1250; Done: late", sheet.text)
        assertTrue(sheet.rows)
    }

    @Test
    fun `slides come in show order with their notes`() {
        fun slide(text: String) = """<p:sld xmlns:a="a" xmlns:p="p"><a:p><a:r><a:t>$text</a:t></a:r></a:p></p:sld>"""
        val file = zip(
            "ppt/presentation.xml" to """<p:presentation xmlns:p="p" xmlns:r="r"><p:sldIdLst><p:sldId r:id="b"/><p:sldId r:id="a"/></p:sldIdLst></p:presentation>""",
            "ppt/_rels/presentation.xml.rels" to """<Relationships><Relationship Id="a" Target="slides/slide1.xml"/><Relationship Id="b" Target="slides/slide2.xml"/></Relationships>""",
            "ppt/slides/slide1.xml" to slide("Second"), "ppt/slides/slide2.xml" to slide("First"),
            "ppt/slides/_rels/slide2.xml.rels" to """<Relationships><Relationship Id="n" Target="../notesSlides/notesSlide1.xml"/></Relationships>""",
            "ppt/notesSlides/notesSlide1.xml" to slide("Say hello"),
        )
        assertEquals(listOf("slide:1" to "First\nSay hello", "slide:2" to "Second"),
            read(DocumentFormat.POWERPOINT, file).map { it.place to it.text })
    }

    @Test
    fun `open document text, sheets and slides are read`() {
        fun content(body: String) = zip("content.xml" to
            """<office:document-content xmlns:office="o" xmlns:text="t" xmlns:table="b" xmlns:draw="d"><office:body>$body</office:body></office:document-content>""")
        val text = read(DocumentFormat.OPEN_TEXT, content(
            "<text:h>Plan</text:h><text:p>A<text:s text:c=\"2\"/>B<text:tab/>C<text:line-break/>D<office:annotation><text:p>hidden</text:p></office:annotation></text:p>"))
        assertEquals("part:Plan", text.single().place)
        assertEquals("A  B\tC\nD", text.single().text)
        val sheet = read(DocumentFormat.OPEN_SHEET, content(
            """<table:table table:name="T1"><table:table-row><table:table-cell><text:p>Name</text:p></table:table-cell><table:table-cell table:number-columns-repeated="2"/><table:table-cell><text:p>Age</text:p></table:table-cell></table:table-row>
               <table:table-row><table:table-cell><text:p>Mia</text:p></table:table-cell><table:table-cell table:number-columns-repeated="2"/><table:table-cell><text:p>7</text:p></table:table-cell><table:table-cell table:number-columns-repeated="16000"/></table:table-row></table:table>"""))
        assertEquals("sheet:T1", sheet.single().place)
        assertEquals("Name: Mia; Age: 7", sheet.single().text)
        val slides = read(DocumentFormat.OPEN_SLIDES, content("<draw:page><text:p>One</text:p></draw:page><draw:page><text:p>Two</text:p></draw:page>"))
        assertEquals(listOf("slide:1", "slide:2"), slides.map { it.place })
    }

    @Test
    fun `an e-book is read in reading order`() {
        val file = zip(
            "META-INF/container.xml" to """<container><rootfiles><rootfile full-path="OEBPS/book.opf"/></rootfiles></container>""",
            "OEBPS/book.opf" to """<package><manifest><item id="c2" href="two%20b.xhtml"/><item id="c1" href="one.xhtml"/><item id="css" href="s.css"/></manifest><spine><itemref idref="c1"/><itemref idref="c2"/></spine></package>""",
            "OEBPS/one.xhtml" to "<!DOCTYPE html><html><head><title>x</title><style>p{}</style></head><body><h1>Chapter 1</h1><p>It was&nbsp;dark &mdash; very.</p></body></html>",
            "OEBPS/two b.xhtml" to "<html><body><p>Morning<br/>came.</p></body></html>",
        )
        val sections = read(DocumentFormat.EPUB, file)
        assertEquals("part:Chapter 1", sections[0].place)
        assertEquals("It was dark — very.", sections[0].text)
        assertEquals("Morning\ncame.", sections[1].text)
    }

    @Test
    fun `web pages lose scripts and tags but keep structure`() {
        val sections = read(DocumentFormat.HTML, text("<html><script>var a='<p>no</p>'</script><body><h2>Prices</h2><ul><li>Tea &#8364;2</li><li>Mug</li></ul><table><tr><td>A</td><td>B</td></tr></table><!-- secret --></body></html>"))
        assertEquals("part:Prices", sections.single().place)
        assertEquals("Tea €2\nMug\nA | B", sections.single().text)
    }

    @Test
    fun `rtf words, accents and unicode are read without the formatting`() {
        val rtf = """{\rtf1\ansi\ansicpg1252{\fonttbl{\f0 Arial;}}{\*\generator Word;}{\info{\title Secret}}\f0\b Gr\'fc\'dfe\b0  to all\par Price: \u8364?5\tab ok\line \{done\}{\pict 0123ab}}"""
        assertEquals("Grüße to all\nPrice: €5\tok\n{done}", read(DocumentFormat.RTF, text(rtf)).single().text)
    }

    @Test
    fun `xml tricks cannot read other files or blow up the memory`() {
        val secret = text("TOP SECRET")
        val outside = """<!DOCTYPE d [<!ENTITY x SYSTEM "file://${secret.path}">]><w:document xmlns:w="w"><w:p><w:r><w:t>a&x;b</w:t></w:r></w:p></w:document>"""
        assertEquals(DocumentProblem.DAMAGED, problem(DocumentFormat.WORD, zip("word/document.xml" to outside)))
        val huge = zip("word/document.xml" to "<w:document xmlns:w=\"w\"><w:p><w:r><w:t>" + " ".repeat(ZipLimits.ENTRY_BYTES.toInt() + 1))
        assertEquals(DocumentProblem.TOO_LARGE, problem(DocumentFormat.WORD, huge))
    }

    @Test
    fun `very long documents are cut at the limit and say so`() {
        val read = DocumentReaders.read(DocumentFormat.TEXT, text("word ".repeat(DocumentReaders.MAX_CHARS / 5 + 500)))
        assertTrue(read.sumOf { it.text.length } <= DocumentReaders.MAX_CHARS)
        assertFalse(read.isEmpty())
    }
}
