package com.ai.tinymodels.data.documents

import androidx.test.platform.app.InstrumentationRegistry
import com.ai.tinymodels.domain.documents.DocumentFormat
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Android's own PDF reader leaves out letters at line ends, which only shows on a real phone. */
class PdfTextDeviceTest {
    @Test
    fun everyLetterOfThePdfIsRead() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        val file = File(app.cacheDir, "pdf-test.pdf")
        try {
            instrumentation.context.assets.open("documents/handbook.pdf").use { input -> file.outputStream().use(input::copyTo) }
            val sections = DocumentReaders.read(DocumentFormat.PDF, file, PdfText(app)::read)
            val text = sections.joinToString(" ") { it.text }.replace(Regex("\\s+"), " ")
            assertEquals("page:1", sections.first().place)
            for (sentence in listOf(
                "The manager is Priya Nair, whose office is on the ground floor.",
                "A replacement key costs 18 euros and takes two working days.",
                "write to the manager at least eleven weeks before your last day.",
                "Fire extinguishers are on floors 1, 3 and 5."
            )) assertTrue("Missing: $sentence", sentence in text)
        } finally {
            file.delete()
        }
    }
}
