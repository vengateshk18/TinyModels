package com.ai.tinymodels.data.imagegen

import com.ai.tinymodels.core.database.GeneratedImageDao
import com.ai.tinymodels.core.database.entities.GeneratedImageEntity
import com.ai.tinymodels.core.database.entities.ImageBenchmarkEntity
import com.ai.tinymodels.core.imagegen.ImageGenerationRequest
import com.ai.tinymodels.data.repository.ChatActivityCipher
import java.awt.image.BufferedImage
import java.io.File
import java.io.IOException
import java.nio.file.Files
import javax.crypto.spec.SecretKeySpec
import javax.imageio.ImageIO
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GeneratedImageRepositoryTest {
    @get:Rule val root = TemporaryFolder()
    private val dao = Records()
    private val cipher = ChatActivityCipher { SecretKeySpec(ByteArray(32) { it.toByte() }, "AES") }
    private val repo by lazy {
        GeneratedImageRepository(root.root, root.root.resolve("cache"), dao, cipher) { error("No URI in unit tests") }
    }
    private val request = ImageGenerationRequest("a private view 🎨", "negative prompt", 64, 64, 1, 1f, 42L)
    private fun render() = File.createTempFile("render-", ".png", root.root.resolve("cache/imagegen-tmp").apply { mkdirs() })
        .also { ImageIO.write(BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB), "png", it) }

    @Test fun saveMovesPngOnlyAfterSuccessfulInsertAndPersistsEncryptedParameters() = runBlocking {
        val tmp = render()
        dao.insert = { check(!root.root.resolve("generated/${it.id}.png").exists()) }
        val saved = repo.save("sdxs", request, tmp)
        assertFalse(tmp.exists())
        assertEquals(root.root.resolve("generated/${saved.id}.png"), saved.file)
        assertEquals(64, ImageIO.read(saved.file).width)
        val record = dao.rows.value.single()
        assertFalse(record.metadata.contains("private view"))
        val png = saved.file.readBytes().toString(Charsets.ISO_8859_1)
        assertTrue(png.contains(record.metadata))
        assertFalse(png.contains("private view"))
        assertEquals(saved, repo.get(saved.id))
        assertEquals(saved, repo.observe(saved.id).first())
        assertEquals(request, saved.request)
        assertEquals(saved.file.length(), saved.sizeBytes)
    }

    @Test fun saveToPhoneWritesAMetadataFreeCopyNamedByItsDateAndCleansUp() = runBlocking {
        val published = mutableListOf<Pair<String, ByteArray>>()
        val phoneRepo = GeneratedImageRepository(
            root.root, root.root.resolve("cache"), dao, cipher,
            phoneAlbum = { file, name -> published += name to file.readBytes() },
        ) { error("No URI in unit tests") }
        val saved = phoneRepo.save("sdxs", request, render())
        phoneRepo.saveToPhone(saved.id)
        val (name, bytes) = published.single()
        assertTrue(name, Regex("""TinyModels_\d{8}_\d{6}\.png""").matches(name))
        assertEquals(64, ImageIO.read(bytes.inputStream()).width)
        val png = bytes.toString(Charsets.ISO_8859_1)
        assertFalse("The phone copy must not carry the sealed prompt", png.contains(dao.rows.value.single().metadata))
        assertTrue(root.root.resolve("cache/generated-shares").listFiles().orEmpty().isEmpty())
    }

    @Test fun aFailedPhoneSaveLeavesNoTemporaryCopy() = runBlocking {
        val phoneRepo = GeneratedImageRepository(
            root.root, root.root.resolve("cache"), dao, cipher,
            phoneAlbum = { _, _ -> throw IOException("storage full") },
        ) { error("No URI in unit tests") }
        val saved = phoneRepo.save("sdxs", request, render())
        assertTrue(runCatching { phoneRepo.saveToPhone(saved.id) }.exceptionOrNull() is IOException)
        assertTrue(root.root.resolve("cache/generated-shares").listFiles().orEmpty().isEmpty())
        assertTrue(saved.file.exists())
    }

    @Test fun phoneFileNamesUseTheLocalCaptureTime() {
        val utc = java.util.TimeZone.getTimeZone("UTC")
        assertEquals("TinyModels_20261217_090501.png", phoneImageName(1_797_498_301_000L, utc))
    }

    @Test fun insertFailureLeavesNoOutputOrTempAndASpoofedInputIsNeverRemoved() = runBlocking {
        val tmp = render()
        dao.insert = { throw IOException("simulated DB failure") }
        assertTrue(runCatching { repo.save("sdxs", request, tmp) }.exceptionOrNull() is IOException)
        assertFalse(tmp.exists())
        assertTrue(dao.rows.value.isEmpty())
        assertTrue(root.root.resolve("generated").listFiles().orEmpty().isEmpty())
        val outside = render().copyTo(root.root.resolve("outside.png"))
        assertTrue(runCatching { repo.save("sdxs", request, outside) }.isFailure)
        assertTrue(outside.exists())
        val link = render().also { it.delete() }
        Files.createSymbolicLink(link.toPath(), outside.toPath())
        assertTrue(runCatching { repo.save("sdxs", request, link) }.isFailure)
        assertTrue(outside.exists())
        assertTrue(runCatching { repo.delete("../outside") }.isFailure)
    }

    @Test fun corruptAndWrongSizePngRejectedBeforeRegistration() = runBlocking {
        val corrupt = render().apply { writeBytes(readBytes().dropLast(4).toByteArray()) }
        val badCrc = render().apply { writeBytes(readBytes().also { it[it.lastIndex] = 0 }) }
        for (tmp in listOf(corrupt, badCrc)) {
            assertTrue(runCatching { repo.save("sdxs", request, tmp) }.isFailure)
            assertFalse(tmp.exists())
        }
        assertTrue(runCatching { repo.save("sdxs", request.copy(width = 128), render()) }.isFailure)
        assertTrue(dao.rows.value.isEmpty())
    }

    @Test fun newestFirstAndMissingFilesArePrunedAlongsideCrashOrphans() = runBlocking {
        val first = repo.save("sdxs", request, render())
        val second = repo.save("sdxs", request.copy(seed = 12), render())
        assertEquals(listOf(second.id, first.id), repo.observeAll().first().map { it.id })
        val orphan = first.file.copyTo(first.file.resolveSibling("6d6f3325-1240-4d44-9612-5a3fc33ab755.png"))
        val unrelated = first.file.copyTo(first.file.resolveSibling("unrelated.png"))
        assertTrue(first.file.delete())
        assertEquals(listOf(second), repo.observeAll().first())
        assertFalse(orphan.exists())
        assertTrue(unrelated.exists())
        repo.delete(first.id)
        repo.delete(second.id)
        assertFalse(second.file.exists())
        assertNull(repo.get(second.id))
        assertTrue(dao.rows.value.isEmpty())
    }

    @Test fun galleryCleanupCannotSweepAnInFlightInsert() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        dao.insert = { started.complete(Unit); release.await() }
        val result = async { repo.save("sdxs", request, render()) }
        started.await()
        val observer = async { repo.observeAll().first() }
        release.complete(Unit)
        assertEquals(listOf(result.await()), observer.await())
        assertTrue(result.await().file.exists())
    }

    @Test fun shareAndChatCopiesAreIndependentAndContainNoParameters() = runBlocking {
        val saved = repo.save("sdxs", request, render())
        val share = repo.shareFile(saved.id)
        dao.chats["a"] = null
        repo.setChatWallpaper("a", saved.id)
        val copy = File(requireNotNull(dao.chats["a"]))
        assertNotEquals(copy, saved.file)
        assertNotEquals(copy, share)
        repo.deleteAll()
        assertFalse(saved.file.exists())
        for (image in listOf(copy, share)) {
            assertEquals(64, ImageIO.read(image).width)
            assertFalse(image.readBytes().toString(Charsets.ISO_8859_1).contains("tEXt"))
        }
        dao.chats["fork"] = copy.path
        repo.setChatWallpaper("a", null)
        assertTrue(copy.exists())
        repo.setChatWallpaper("fork", null)
        assertFalse(copy.exists())
    }

    @Test fun missingChatDoesNotLeaveACopyAndBenchmarkKeepsLatestPerModel() = runBlocking {
        val saved = repo.save("sdxs", request, render())
        assertTrue(runCatching { repo.setChatWallpaper("missing", saved.id) }.isFailure)
        assertTrue(root.root.resolve("chat-wallpapers").listFiles().orEmpty().isEmpty())
        val result = ImageBenchmarkResult("sdxs", 120, 3300, 3420, 900)
        repo.saveBenchmark(result)
        repo.saveBenchmark(result.copy(peakRamMb = 950))
        assertEquals(result.copy(peakRamMb = 950), repo.observeBenchmark("sdxs").first())
        assertNull(repo.observeBenchmark("other").first())
    }


    @Test fun recoveringGalleryReclaimsOnlyExpiredTemporarySharesAndAbandonedRenders() = runBlocking {
        val saved = repo.save("sdxs", request, render())
        val expired = repo.shareFile(saved.id)
        val active = repo.shareFile(saved.id)
        val old = render()
        val inFlight = render()
        val unrelated = File(expired.parentFile, "keep.png").apply { writeBytes(byteArrayOf(1)) }
        for (file in listOf(expired, old, unrelated)) check(file.setLastModified(1234567890000))
        repo.observeAll().first()
        assertFalse(expired.exists())
        assertFalse(old.exists())
        assertTrue(inFlight.exists())
        assertTrue(active.exists())
        assertTrue(unrelated.exists())
    }

    @Test fun failureToMoveAfterInsertRollsBackAndDeletesStagingFile() = runBlocking {
        dao.insert = { row -> root.root.resolve("generated/${row.id}.png").mkdir() }
        val tmp = render()
        assertTrue(runCatching { repo.save("sdxs", request, tmp) }.isFailure)
        assertFalse(tmp.exists())
        assertTrue(dao.rows.value.isEmpty())
        assertTrue(root.root.resolve("generated").listFiles().orEmpty().none { it.isFile })
    }

    @Test fun nativePngTextIsNeverExposedInExportsAndCorruptPrivateDataIsNotDisplayed() = runBlocking {
        val tmp = render()
        val png = tmp.readBytes()
        val bytes = "parameters\u0000\u0000\u0000\u0000\u0000sensitive text".toByteArray()
        val chunk = java.io.ByteArrayOutputStream()
        val payload = "iTXt".toByteArray() + bytes
        java.io.DataOutputStream(chunk).use { stream ->
            stream.writeInt(bytes.size)
            stream.write(payload)
            stream.writeInt(java.util.zip.CRC32().apply { update(payload) }.value.toInt())
        }
        tmp.writeBytes(png.copyOfRange(0, 33) + chunk.toByteArray() + png.copyOfRange(33, png.size))
        val saved = repo.save("sdxs", request, tmp)
        for (image in listOf(saved.file, repo.shareFile(saved.id))) {
            val text = image.readBytes().toString(Charsets.ISO_8859_1)
            assertFalse(text.contains("iTXt"))
            assertFalse(text.contains("sensitive text"))
        }
        dao.rows.value = listOf(dao.rows.value.single().copy(metadata = "invalid"))
        assertNull(repo.get(saved.id))
        assertTrue(repo.observeAll().first().isEmpty())
        // A temporary Keystore failure must not destroy artwork.
        assertTrue(saved.file.isFile)
        assertEquals(1, repo.usage().count)
    }

    @Test fun everyModelKnowsItsPicturesTheNewestOneAndItsMeasuredTime() = runBlocking {
        repo.save("sdxs", request, render())
        val newest = repo.save("sdxs", request, render())
        repo.save("lcm", request, render())
        repo.saveBenchmark(ImageBenchmarkResult("sdxs", 1, 2, 48_000, 3, 4))
        val use = repo.observeUse().first().associateBy { it.modelId }
        assertEquals(setOf("sdxs", "lcm"), use.keys)
        assertEquals(2, use.getValue("sdxs").count)
        assertEquals(newest.file, use.getValue("sdxs").newest)
        assertEquals(newest.createdAt, use.getValue("sdxs").lastAt)
        assertEquals(48_000L, use.getValue("sdxs").msPerPicture)
        assertEquals(null, use.getValue("lcm").msPerPicture)
    }

    private class Records : GeneratedImageDao {
        val rows = MutableStateFlow<List<GeneratedImageEntity>>(emptyList())
        private val benchmarks = MutableStateFlow<Map<String, ImageBenchmarkEntity>>(emptyMap())
        val chats = mutableMapOf<String, String?>()
        var insert: suspend (GeneratedImageEntity) -> Unit = {}
        override suspend fun insert(row: GeneratedImageEntity) {
            insert.invoke(row)
            rows.value = listOf(row) + rows.value
        }
        override suspend fun get(id: String) = rows.value.find { it.id == id }
        override fun observeAll() = rows
        override fun observeCount() = rows.map { it.size }
        override fun observe(id: String) = rows.map { list -> list.find { it.id == id } }
        override suspend fun listAll() = rows.value
        override suspend fun delete(id: String) { rows.value = rows.value.filterNot { it.id == id } }
        override suspend fun deleteAll() { rows.value = emptyList() }
        override suspend fun upsertBenchmark(result: ImageBenchmarkEntity) { benchmarks.value += result.modelId to result }
        override fun observeBenchmark(modelId: String) = benchmarks.map { it[modelId] }
        override fun observeBenchmarks() = benchmarks.map { it.values.toList() }
        override suspend fun clearBenchmarks() { benchmarks.value = emptyMap() }
        override fun observeWallpaper(chatId: String) = MutableStateFlow(chats[chatId])
        override suspend fun wallpaperPaths() = chats.values.filterNotNull()
        override suspend fun updateWallpaper(chatId: String, path: String?): Int {
            if (chatId !in chats) return 0
            chats[chatId] = path
            return 1
        }
        override suspend fun clearWallpapers() { chats.keys.forEach { chats[it] = null } }
    }
}
