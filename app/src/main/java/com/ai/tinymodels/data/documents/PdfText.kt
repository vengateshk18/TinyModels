package com.ai.tinymodels.data.documents

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.PdfRendererPreV
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ext.SdkExtensions
import androidx.annotation.RequiresExtension
import androidx.annotation.RequiresApi
import com.ai.tinymodels.domain.documents.DocumentProblem
import com.ai.tinymodels.domain.documents.UnreadableDocument
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.io.IOException

/**
 * Reads a PDF page by page with PDFBox. Android 15 has its own reader, but it leaves out the last letters
 * of many lines ("The manager" became "T manager"), so it only helps with files PDFBox cannot open.
 */
internal class PdfText(private val context: Context) {
    fun read(file: File, out: SectionWriter) {
        var letters = 0
        val page: (Int, String) -> Unit = { index, text ->
            letters += text.count(Char::isLetterOrDigit)
            out.start("page:${index + 1}")
            out.lines(rejoin(text))
        }
        try {
            val pages = try {
                pdfBox(file)
            } catch (failure: InvalidPasswordException) {
                throw failure
            } catch (failure: IOException) {
                android(file) ?: throw failure
            } catch (failure: RuntimeException) {
                // PDFBox trips over some broken fonts and tables.
                android(file) ?: throw IOException(failure)
            }
            pages.forEachIndexed(page)
        } catch (failure: SecurityException) {
            throw UnreadableDocument(DocumentProblem.PROTECTED, failure)
        } catch (failure: InvalidPasswordException) {
            throw UnreadableDocument(DocumentProblem.PROTECTED, failure)
        }
        // Scanned pages are pictures. A stamp or a page number does not make them readable.
        if (letters < MIN_LETTERS) throw UnreadableDocument(DocumentProblem.NO_TEXT_LAYER)
    }

    private fun pdfBox(file: File): List<String> {
        PDFBoxResourceLoader.init(context.applicationContext)
        return PDDocument.load(file, MemoryUsageSetting.setupMixed(PDFBOX_MEMORY)).use { pdf ->
            val stripper = PDFTextStripper().apply { sortByPosition = true }
            List(pdf.numberOfPages) { index ->
                stripper.startPage = index + 1
                stripper.endPage = index + 1
                stripper.getText(pdf)
            }
        }
    }

    /** Null where Android cannot read text from a PDF. */
    private fun android(file: File): List<String>? = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM -> modern(file)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= PDF_EXTENSION -> updated(file)
        else -> null
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun modern(file: File): List<String> =
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            List(pdf.pageCount) { index -> pdf.openPage(index).use { page -> page.textContents.joinToString("\n") { it.text } } }
        }

    @RequiresExtension(extension = Build.VERSION_CODES.S, version = PDF_EXTENSION)
    private fun updated(file: File): List<String> =
        PdfRendererPreV(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            List(pdf.pageCount) { index -> pdf.openPage(index).use { page -> page.textContents.joinToString("\n") { it.text } } }
        }

    internal companion object {
        const val PDF_EXTENSION = 13
        private const val MIN_LETTERS = 20
        private const val PDFBOX_MEMORY = 32L * 1024 * 1024
        private val HYPHEN = Regex("(\\p{Ll})[-\u00AD]\\n(\\p{Ll})")
        private val WRAPPED = Regex("(?<=[\\p{L}\\p{N},;)])\\n(?=[\\p{Ll}(])")

        /** PDF lines end where the page does. Joining them again keeps sentences whole. */
        fun rejoin(text: String): String = text.replace("\r\n", "\n").replace('\r', '\n').replace(HYPHEN, "$1$2").replace(WRAPPED, " ")
    }
}
