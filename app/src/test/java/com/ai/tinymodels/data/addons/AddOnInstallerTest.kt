package com.ai.tinymodels.data.addons

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AddOnInstallerTest {
    @get:Rule val folder = TemporaryFolder()
    private val served = mutableMapOf("https://x/a" to "alpha".toByteArray(), "https://x/b" to "beta!!".toByteArray())
    private val asked = mutableListOf<String>()
    private var failAfter: Int? = null

    private fun hash(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    private val files = listOf(
        AddOnFile("a.bin", "https://x/a", 5, hash("alpha")), AddOnFile("b.bin", "https://x/b", 6, hash("beta!!"))
    )
    private val installer get() = AddOnInstaller(folder.root.resolve("pack")) { url, part, _, progress ->
        asked += url
        val bytes = served.getValue(url)
        failAfter?.let {
            part.writeBytes(bytes.copyOf(it))
            throw IOException("connection lost")
        }
        part.writeBytes(bytes)
        progress(bytes.size.toLong())
    }

    @Test
    fun `a finished download is checked and becomes available`() = runBlocking {
        assertFalse(installer.installed(files))
        val seen = mutableListOf<Long>()
        installer.install(files) { done, total -> assertEquals(11L, total); seen += done }
        assertTrue(installer.installed(files))
        assertEquals("beta!!", installer.file("b.bin").readText())
        assertEquals(11L, seen.last())
        assertEquals(seen.sorted(), seen)
    }

    @Test
    fun `a file with the wrong content is thrown away and never used`() = runBlocking {
        served["https://x/b"] = "BETA!!".toByteArray()
        try {
            installer.install(files) { _, _ -> }
            fail()
        } catch (failure: DamagedAddOn) {
            assertFalse(installer.installed(files))
            assertFalse(folder.root.resolve("pack/b.bin").exists())
            assertEquals(listOf("a.bin"), folder.root.resolve("pack").list()!!.toList())
        }
    }

    @Test
    fun `an interrupted download keeps what it has and skips finished files`() = runBlocking {
        installer.install(files.take(1)) { _, _ -> }
        failAfter = 3
        try {
            installer.install(files) { _, _ -> }
            fail()
        } catch (_: IOException) {
        }
        assertEquals(3L, folder.root.resolve("pack/b.bin.part").length())
        failAfter = null
        asked.clear()
        installer.install(files) { _, _ -> }
        assertEquals(listOf("https://x/b"), asked)
        assertTrue(installer.installed(files))
    }

    @Test
    fun `removing leaves nothing behind`() = runBlocking {
        installer.install(files) { _, _ -> }
        assertEquals(11L, installer.bytesUsed())
        installer.remove()
        assertFalse(installer.installed(files))
        assertEquals(0L, installer.bytesUsed())
        assertFalse(File(folder.root, "pack").exists())
    }
}
