package com.ai.tinymodels.data.publishers

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PublisherAvatarRepositoryTest {
    private val directory: File = Files.createTempDirectory("avatars").toFile()
    private var now = 1_000_000L
    private val texts = mutableMapOf<String, String>()
    private val images = mutableMapOf<String, ByteArray>()
    private val requested = mutableListOf<String>()

    private fun repository() = PublisherAvatarRepository(
        directory = directory,
        fetchText = { url -> requested += url; texts[url] },
        fetchBytes = { url -> requested += url; images[url] },
        clock = { now },
    )

    private val png = byteArrayOf(1, 2, 3)

    @Test fun onlyRealPublisherNamesAreLookedUp() {
        assertTrue(PublisherAvatarRepository.isPublisher("google"))
        assertTrue(PublisherAvatarRepository.isPublisher("litert-community"))
        assertTrue(PublisherAvatarRepository.isPublisher("Qwen"))
        assertFalse(PublisherAvatarRepository.isPublisher("../secret"))
        assertFalse(PublisherAvatarRepository.isPublisher("two words"))
        assertFalse(PublisherAvatarRepository.isPublisher(""))
    }

    @Test fun avatarAddressesMustBeHttps() {
        assertEquals(
            "https://cdn-avatars.huggingface.co/a.png",
            PublisherAvatarRepository.avatarUrl("{\"avatarUrl\":\"https://cdn-avatars.huggingface.co/a.png\"}")
        )
        assertNull(PublisherAvatarRepository.avatarUrl("{\"avatarUrl\":\"http://example.org/a.png\"}"))
        assertNull(PublisherAvatarRepository.avatarUrl("{\"error\":\"Not found\"}"))
        assertNull(PublisherAvatarRepository.avatarUrl("not json"))
    }

    @Test fun organizationsAreTriedFirstThenUsersAndTheImageIsCached() = runBlocking {
        texts["https://huggingface.co/api/users/bartowski/avatar"] = "{\"avatarUrl\":\"https://cdn.example/b.png\"}"
        images["https://cdn.example/b.png"] = png
        assertArrayEquals(png, repository().avatar("bartowski"))
        assertEquals(
            listOf(
                "https://huggingface.co/api/organizations/bartowski/avatar",
                "https://huggingface.co/api/users/bartowski/avatar",
                "https://cdn.example/b.png",
            ),
            requested
        )
        requested.clear()
        assertArrayEquals(png, repository().avatar("bartowski"))
        assertTrue("a cached logo needs no network", requested.isEmpty())
    }

    @Test fun aPublisherWithoutALogoIsNotAskedAgainForADay() = runBlocking {
        assertNull(repository().avatar("nobody"))
        requested.clear()
        assertNull(repository().avatar("nobody"))
        assertTrue(requested.isEmpty())
        now += PublisherAvatarRepository.MISSING_TTL_MS + 1
        repository().avatar("nobody")
        assertTrue(requested.isNotEmpty())
    }

    @Test fun oldLogosAreRefreshedButKeptWhenOffline() = runBlocking {
        texts["https://huggingface.co/api/organizations/google/avatar"] = "{\"avatarUrl\":\"https://cdn.example/g.png\"}"
        images["https://cdn.example/g.png"] = png
        repository().avatar("google")
        now += PublisherAvatarRepository.FRESH_TTL_MS + 1
        texts.clear()
        images.clear()
        assertArrayEquals("stale beats nothing", png, repository().avatar("google"))
    }

    @Test fun concurrentCallersShareOneLookup() = kotlinx.coroutines.test.runTest {
        val requests = mutableListOf<String>()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val repo = PublisherAvatarRepository(
            directory,
            fetchText = { url ->
                requests += url
                gate.await()
                if ("/users/" in url) "{\"avatarUrl\":\"https://cdn.example/a.png\"}" else null
            },
            fetchBytes = { url -> requests += url; png },
            clock = { now },
        )
        val callers = List(20) { async { repo.avatar("google") } }
        testScheduler.runCurrent()
        gate.complete(Unit)
        callers.forEach { assertArrayEquals(png, it.await()) }
        assertEquals(PublisherAvatarRepository.endpoints("google") + "https://cdn.example/a.png", requests)
        assertEquals(listOf("google.img"), directory.list().orEmpty().toList())
    }

    @Test fun invalidNamesNeverTouchTheNetwork() = runBlocking {
        assertNull(repository().avatar("../etc"))
        assertTrue(requested.isEmpty())
    }
}
