package com.ai.tinymodels.data.documents

import com.ai.tinymodels.domain.documents.DocumentProblem
import com.ai.tinymodels.domain.documents.UnreadableDocument
import java.io.BufferedInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

internal object ZipLimits {
    /** A tiny file can unpack to gigabytes. Real documents stay far below this. */
    const val ENTRY_BYTES = 48L * 1024 * 1024
}

/** The parts of an Office, OpenDocument or EPUB file. */
internal class ZipParts(file: File) : AutoCloseable {
    private val zip = ZipFile(file)

    fun has(name: String) = zip.getEntry(name) != null

    fun <T> open(name: String, read: (InputStream) -> T): T? {
        val entry = zip.getEntry(name) ?: return null
        return Limited(zip.getInputStream(entry)).use(read)
    }

    fun require(name: String, handler: XmlHandler) {
        if (!xml(name, handler)) throw UnreadableDocument(DocumentProblem.DAMAGED)
    }

    fun xml(name: String, handler: XmlHandler): Boolean = open(name) { stream ->
        val input = BufferedInputStream(stream, 8192)
        input.mark(HEAD)
        val head = ByteArray(HEAD).let { buffer -> String(buffer, 0, maxOf(0, input.read(buffer)), Charsets.ISO_8859_1) }
        input.reset()
        // Documents never define their own entities; files that try to break the reader do.
        if ("<!ENTITY" in head) throw UnreadableDocument(DocumentProblem.DAMAGED)
        SAXParserFactory.newInstance().newSAXParser().parse(input, handler)
        true
    } ?: false

    override fun close() = zip.close()

    private class Limited(input: InputStream) : FilterInputStream(input) {
        private var left = ZipLimits.ENTRY_BYTES

        override fun read(): Int = super.read().also { if (it >= 0) count(1) }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            super.read(buffer, offset, length).also { if (it > 0) count(it) }

        private fun count(bytes: Int) {
            left -= bytes
            if (left < 0) throw UnreadableDocument(DocumentProblem.TOO_LARGE)
        }
    }

    private companion object {
        const val HEAD = 4096
    }
}

/** SAX with names cut to their local part: "w:p" and "p" are the same to a reader. */
internal abstract class XmlHandler : DefaultHandler() {
    open fun start(name: String, attribute: (String) -> String?) = Unit
    open fun end(name: String) = Unit
    open fun text(value: String) = Unit

    final override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) =
        start(local(qName, localName)) { wanted ->
            // A wanted name with a prefix is matched whole; "r:id" and "id" can sit side by side.
            if (':' in wanted) attributes.getValue(wanted)
            else (0 until attributes.length).firstOrNull { local(attributes.getQName(it), attributes.getLocalName(it)) == wanted }
                ?.let(attributes::getValue)
        }

    final override fun endElement(uri: String?, localName: String?, qName: String?) = end(local(qName, localName))
    final override fun characters(ch: CharArray, start: Int, length: Int) = text(String(ch, start, length))

    /** Never fetch anything a document points to. */
    override fun resolveEntity(publicId: String?, systemId: String?) = InputSource("".reader())

    private fun local(qName: String?, localName: String?) =
        (qName?.takeIf(String::isNotEmpty) ?: localName.orEmpty()).substringAfterLast(':')
}
