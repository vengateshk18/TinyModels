package com.ai.tinymodels.data.documents

import com.ai.tinymodels.domain.documents.DocumentFormat
import com.ai.tinymodels.domain.documents.DocumentProblem
import com.ai.tinymodels.domain.documents.DocumentSection
import com.ai.tinymodels.domain.documents.UnreadableDocument
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipException
import org.xml.sax.SAXException

/** Turns a file into plain text, piece by piece, without any big library. */
object DocumentReaders {
    /** About a thousand book pages. More would take a phone very long to search through. */
    const val MAX_CHARS = 3_000_000
    private const val MAX_TEXT_BYTES = 24L * 1024 * 1024

    /** [pdf] needs Android's PDF support, so it comes from outside. */
    fun read(
        format: DocumentFormat, file: File, pdf: (File, SectionWriter) -> Unit = { _, _ -> throw UnreadableDocument(DocumentProblem.UNSUPPORTED) }
    ): List<DocumentSection> {
        val out = SectionWriter(MAX_CHARS)
        try {
            when (format) {
                DocumentFormat.PDF -> pdf(file, out)
                DocumentFormat.WORD -> OfficeReader(file).word(out)
                DocumentFormat.EXCEL -> OfficeReader(file).excel(out)
                DocumentFormat.POWERPOINT -> OfficeReader(file).powerPoint(out)
                DocumentFormat.OPEN_TEXT, DocumentFormat.OPEN_SHEET, DocumentFormat.OPEN_SLIDES -> OpenDocumentReader(file).read(out)
                DocumentFormat.EPUB -> EpubReader(file).read(out)
                DocumentFormat.RTF -> RtfReader(bytes(file)).read(out)
                DocumentFormat.HTML -> HtmlReader.read(plainText(file), out)
                DocumentFormat.CSV -> Csv.read(plainText(file), out)
                DocumentFormat.MARKDOWN -> markdown(plainText(file), out)
                DocumentFormat.TEXT -> out.lines(plainText(file))
            }
        } catch (_: SectionWriter.Full) {
            // Everything up to the limit is still useful.
        } catch (failure: ZipException) {
            throw UnreadableDocument(if (isOle(file)) DocumentProblem.PROTECTED else DocumentProblem.DAMAGED, failure)
        } catch (failure: SAXException) {
            // The parser wraps what the reader itself threw.
            when (val cause = failure.exception) {
                is SectionWriter.Full -> Unit
                is UnreadableDocument -> throw cause
                else -> throw UnreadableDocument(DocumentProblem.DAMAGED, failure)
            }
        } catch (failure: IOException) {
            throw UnreadableDocument(DocumentProblem.DAMAGED, failure)
        }
        return out.finish().ifEmpty { throw UnreadableDocument(DocumentProblem.EMPTY) }
    }

    /** Password-protected Office files are wrapped in the old binary container. */
    private fun isOle(file: File): Boolean = file.inputStream().use { input ->
        val head = ByteArray(OLE.size)
        input.read(head) == OLE.size && head.contentEquals(OLE)
    }

    private fun bytes(file: File): ByteArray {
        if (file.length() > MAX_TEXT_BYTES) throw UnreadableDocument(DocumentProblem.TOO_LARGE)
        return file.readBytes()
    }

    internal fun plainText(file: File): String = decode(bytes(file))

    internal fun decode(bytes: ByteArray): String {
        fun starts(vararg mark: Int) = bytes.size >= mark.size && mark.indices.all { bytes[it] == mark[it].toByte() }
        val text = when {
            starts(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            starts(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            starts(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            else -> try {
                Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
            } catch (_: CharacterCodingException) {
                String(bytes, Charset.forName("windows-1252"))
            }
        }
        val sample = text.take(20_000)
        val strange = sample.count { it < ' ' && it !in "\n\r\t\u000C" || it == '\uFFFD' }
        if (strange > sample.length / 100) throw UnreadableDocument(DocumentProblem.NOT_TEXT)
        return text
    }

    private fun markdown(text: String, out: SectionWriter) {
        var code = false
        text.lineSequence().forEach { line ->
            if (line.trimStart().startsWith("```")) code = !code
            val heading = if (code) null else HEADING.matchEntire(line)
            if (heading != null) out.start("part:" + heading.groupValues[1]) else out.line(line)
        }
    }

    private val HEADING = Regex("""\s{0,3}#{1,6}\s+(.+?)\s*#*\s*""")
    private val OLE = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())
}

/** Collects lines into sections and stops the reader once [limit] characters are in. */
class SectionWriter(private val limit: Int) {
    class Full : RuntimeException() {
        override fun fillInStackTrace(): Throwable = this
    }

    private val sections = mutableListOf<DocumentSection>()
    private val text = StringBuilder()
    private var place: String? = null
    private var rows = false
    private var used = 0

    fun start(place: String?, rows: Boolean = false) {
        close()
        this.place = place?.let { it.replace(SPACES, " ").trim().take(MAX_PLACE) }
        this.rows = rows
    }

    fun line(value: String) {
        val line = value.trimEnd().replace("\u0000", "")
        if (used + line.length + 1 > limit) {
            text.append(line, 0, (limit - used - 1).coerceIn(0, line.length))
            used = limit
            throw Full()
        }
        text.append(line).append('\n')
        used += line.length + 1
    }

    fun lines(value: String) = value.lineSequence().forEach(::line)

    fun finish(): List<DocumentSection> {
        close()
        return sections
    }

    private fun close() {
        val body = text.toString().replace(GAPS, "\n\n").trim('\n', ' ', '\r', '\u000C')
        text.setLength(0)
        if (body.isNotEmpty()) sections += DocumentSection(place, body, rows)
    }

    private companion object {
        const val MAX_PLACE = 120
        val SPACES = Regex("\\s+")
        val GAPS = Regex("\n[\\s]*\n[\\s]*\n")
    }
}
