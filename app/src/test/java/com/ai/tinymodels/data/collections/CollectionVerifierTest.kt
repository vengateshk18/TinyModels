package com.ai.tinymodels.data.collections

import com.ai.tinymodels.domain.model.ModelCollection
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionVerifierTest {
    private val file: File = File(Files.createTempDirectory("collections").toFile(), "checked.json")
    private var now = 5_000L
    private val loaded = mutableListOf<String>()
    private val checked = mutableListOf<String>()
    private var fullIds: Map<String, List<String>> = emptyMap()
    private var eligible: Set<String> = emptySet()
    private var failing: Set<String> = emptySet()

    private fun verifier() = CollectionVerifier(
        cache = CollectionVerificationCache(file) { now },
        loadModelIds = { slug -> loaded += slug; fullIds.getValue(slug) },
        isEligible = { id ->
            checked += id
            if (id in failing) throw IOException("offline")
            id in eligible
        },
    )

    private fun collection(slug: String, preview: List<String>) =
        ModelCollection(slug = slug, title = slug, description = "", owner = "o", modelIds = preview)

    @Test fun aCollectionWithoutModelsIsHiddenWithoutAnyRequest() = runBlocking {
        assertEquals(false, verifier().verify(collection("o/empty", emptyList())))
        assertTrue(loaded.isEmpty())
    }

    @Test fun checkingStopsAtTheFirstModelThatCanBeDownloaded() = runBlocking {
        fullIds = mapOf("o/c" to listOf("o/a", "o/b", "o/c"))
        eligible = setOf("o/b")
        assertEquals(true, verifier().verify(collection("o/c", listOf("o/a"))))
        assertEquals(listOf("o/a", "o/b"), checked)
    }

    @Test fun likelyRunnableRepositoriesAreCheckedFirst() = runBlocking {
        fullIds = mapOf("o/c" to listOf("o/plain-model", "o/small-model-GGUF"))
        eligible = setOf("o/small-model-GGUF")
        verifier().verify(collection("o/c", listOf("o/plain-model")))
        assertEquals(listOf("o/plain-model", "o/small-model-GGUF"), checked)
    }

    @Test fun onlyTheModelsTheDetailScreenShowsCount() = runBlocking {
        val ids = (1..30).map { "o/m$it" }
        fullIds = mapOf("o/c" to ids)
        eligible = setOf("o/m25")
        assertEquals(false, verifier().verify(collection("o/c", ids.take(4))))
        assertEquals(CollectionVerifier.MODELS_CHECKED, checked.size)
    }

    @Test fun resultsAreRememberedAcrossLaunchesUntilTheyExpire() = runBlocking {
        fullIds = mapOf("o/c" to listOf("o/a"))
        verifier().verify(collection("o/c", listOf("o/a")))
        loaded.clear()
        assertEquals(false, verifier().verify(collection("o/c", listOf("o/a"))))
        assertTrue(loaded.isEmpty())
        now += CollectionVerificationCache.TTL_MS + 1
        verifier().verify(collection("o/c", listOf("o/a")))
        assertEquals(listOf("o/c"), loaded)
    }

    @Test fun aNetworkFailureIsUnknownAndNotRemembered() = runBlocking {
        fullIds = mapOf("o/c" to listOf("o/a"))
        failing = setOf("o/a")
        assertNull(verifier().verify(collection("o/c", listOf("o/a"))))
        failing = emptySet()
        eligible = setOf("o/a")
        assertEquals(true, verifier().verify(collection("o/c", listOf("o/a"))))
    }

    @Test fun cacheCompactsExpiredAndOldestEntries() = runBlocking {
        val cache = CollectionVerificationCache(file) { now }
        cache.put("stale", true)
        now += CollectionVerificationCache.TTL_MS + 1
        for (i in 1..502) {
            now++
            cache.put("o/$i", true)
        }
        val json = org.json.JSONObject(file.readText())
        assertEquals(500, json.length())
        assertFalse(json.has("stale"))
        assertFalse(json.has("o/1"))
        assertFalse(json.has("o/2"))
        assertTrue(json.has("o/502"))
    }

    @Test fun publishersArePagedInAFixedOrder() {
        val first = CollectionCatalog.owners(0)
        val second = CollectionCatalog.owners(1)
        assertEquals(CollectionCatalog.OWNERS_PER_PAGE, first.size)
        assertTrue(first.intersect(second.toSet()).isEmpty())
        assertTrue("litert-community" in first)
        assertTrue(CollectionCatalog.hasMore(0))
        assertFalse(CollectionCatalog.hasMore(CollectionCatalog.pageCount - 1))
    }
}
