package com.ai.tinymodels.core.inference.gguf

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * libgguf_lib.so throws C++ exceptions through libc++_shared.so, whose unwinder
 * is private. Its cleanup landing pads call `_Unwind_Resume` through the dynamic
 * linker. libpdfium.so also exports an unwinder; when that one wins, it hands
 * its own cursor to libc++_shared's personality and the process dies with
 * SIGBUS instead of the exception being caught. These tests read the shipped
 * AAR and check which library the Android linker would bind each import to.
 */
class GgufUnwinderLinkageTest {
    private val shim = "libtmunwd.so"
    private val abis = listOf("arm64-v8a", "x86_64")

    @Test fun unwinderImportsOfGgufBindToTheShimNotPdfium() = forEachAbi { libs ->
        val gguf = libs.getValue("libgguf_lib.so")
        val order = loadOrder("libgguf_lib.so", libs)
        val unwinderImports = gguf.undefined.filter { it.startsWith("_Unwind_") }
        assertTrue("gguf imports the unwinder", "_Unwind_Resume" in unwinderImports)
        unwinderImports.forEach { symbol ->
            assertEquals("$symbol binds to", shim, resolve(symbol, order, libs))
        }
    }

    @Test fun pdfiumIsStillLoadedAndStillProvidesItsOwnApi() = forEachAbi { libs ->
        val gguf = libs.getValue("libgguf_lib.so")
        val order = loadOrder("libgguf_lib.so", libs)
        assertTrue("libpdfium.so stays in the load order", "libpdfium.so" in order)
        val pdfImports = gguf.undefined.filter { it.startsWith("FPDF") }
        assertTrue("gguf uses pdfium", pdfImports.isNotEmpty())
        pdfImports.forEach { assertEquals(it, "libpdfium.so", resolve(it, order, libs)) }
    }

    @Test fun everyImportThatResolvedInsideTheAarStillDoes() = forEachAbi { libs ->
        val gguf = libs.getValue("libgguf_lib.so")
        val order = loadOrder("libgguf_lib.so", libs)
        val bundledExports = libs.filterKeys { it != "libgguf_lib.so" }.values.flatMap { it.exported }.toSet()
        gguf.undefined.filter { it in bundledExports }.forEach { symbol ->
            assertNotNull("$symbol resolves", resolve(symbol, order, libs))
        }
    }

    @Test fun theShimOnlyProvidesTheUnwinderAndLeavesTheCxxRuntimeAlone() = forEachAbi { libs ->
        val shimLib = libs.getValue(shim)
        assertTrue(shimLib.exported.containsAll(listOf("_Unwind_Resume", "_Unwind_GetIP", "_Unwind_Backtrace")))
        listOf("__gxx_personality_v0", "__cxa_throw", "__cxa_begin_catch").forEach {
            assertFalse("shim must not export $it", it in shimLib.exported)
        }
        assertEquals(listOf("libpdfium.so"), shimLib.needed.filter { it in libs })
    }

    @Test fun theShimLoadsOnSixteenKilobytePageDevices() = forEachAbi { libs ->
        assertTrue("PT_LOAD alignment", libs.getValue(shim).minLoadAlign >= 16_384)
    }

    private fun forEachAbi(check: (Map<String, ElfLib>) -> Unit) {
        val aar = listOf(File("libs/gguf_lib-release.aar"), File("app/libs/gguf_lib-release.aar")).first { it.exists() }
        ZipFile(aar).use { zip ->
            abis.forEach { abi ->
                val libs = zip.entries().toList()
                    .filter { it.name.startsWith("jni/$abi/") && it.name.endsWith(".so") }
                    .associate { it.name.substringAfterLast('/') to ElfLib.parse(zip.getInputStream(it).readBytes()) }
                try {
                    check(libs)
                } catch (e: AssertionError) {
                    throw AssertionError("[$abi] ${e.message}", e)
                }
            }
        }
    }

    /** Breadth-first like the Android linker's local group; system libs stay as names. */
    private fun loadOrder(root: String, libs: Map<String, ElfLib>): List<String> {
        val order = mutableListOf(root)
        var i = 0
        while (i < order.size) {
            libs[order[i]]?.needed?.forEach { if (it !in order) order += it }
            i++
        }
        return order
    }

    private fun resolve(symbol: String, order: List<String>, libs: Map<String, ElfLib>): String? =
        order.firstOrNull { libs[it]?.exported?.contains(symbol) == true }
}

private class ElfLib(
    val needed: List<String>,
    val exported: Set<String>,
    val undefined: Set<String>,
    val minLoadAlign: Long,
) {
    companion object {
        fun parse(bytes: ByteArray): ElfLib {
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(b.getInt(0) == 0x464c457f && bytes[4].toInt() == 2) { "not ELF64" }
            val phOff = b.getLong(0x20)
            val shOff = b.getLong(0x28)
            val phEntSize = b.getShort(0x36).toInt()
            val phNum = b.getShort(0x38).toInt()
            val shEntSize = b.getShort(0x3A).toInt()
            val shNum = b.getShort(0x3C).toInt()

            var minAlign = Long.MAX_VALUE
            for (i in 0 until phNum) {
                val p = (phOff + i.toLong() * phEntSize).toInt()
                if (b.getInt(p) == 1) minAlign = minOf(minAlign, b.getLong(p + 0x30))
            }

            data class Section(val type: Int, val offset: Long, val size: Long, val link: Int, val entSize: Long)
            val sections = (0 until shNum).map {
                val s = (shOff + it.toLong() * shEntSize).toInt()
                Section(b.getInt(s + 4), b.getLong(s + 0x18), b.getLong(s + 0x20), b.getInt(s + 0x28), b.getLong(s + 0x38))
            }
            fun str(table: Section, at: Long): String {
                var end = (table.offset + at).toInt()
                val start = end
                while (bytes[end] != 0.toByte()) end++
                return String(bytes, start, end - start, Charsets.US_ASCII)
            }

            val dynamic = sections.first { it.type == 6 }
            val dynStr = sections[dynamic.link]
            val needed = mutableListOf<String>()
            var d = dynamic.offset.toInt()
            while (d < dynamic.offset + dynamic.size) {
                val tag = b.getLong(d)
                if (tag == 0L) break
                if (tag == 1L) needed += str(dynStr, b.getLong(d + 8))
                d += 16
            }

            val dynSym = sections.first { it.type == 11 }
            val symStr = sections[dynSym.link]
            val exported = mutableSetOf<String>()
            val undefined = mutableSetOf<String>()
            for (i in 1 until (dynSym.size / dynSym.entSize).toInt()) {
                val s = (dynSym.offset + i * dynSym.entSize).toInt()
                val name = str(symStr, b.getInt(s).toLong() and 0xffffffffL)
                if (name.isEmpty()) continue
                val bind = (bytes[s + 4].toInt() and 0xff) shr 4
                val visibility = bytes[s + 5].toInt() and 3
                val shndx = b.getShort(s + 6).toInt() and 0xffff
                when {
                    shndx == 0 -> undefined += name
                    (bind == 1 || bind == 2) && (visibility == 0 || visibility == 3) -> exported += name
                }
            }
            return ElfLib(needed, exported, undefined, if (minAlign == Long.MAX_VALUE) 0 else minAlign)
        }
    }
}
