package com.ai.tinymodels.data.collections

import com.ai.tinymodels.domain.model.ModelCollection
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/**
 * Remembers whether a collection has at least one model TinyModels can download, so
 * empty collections stay hidden without re-checking on every visit.
 */
class CollectionVerificationCache(private val file: File, private val clock: () -> Long) {
    private val lock = Mutex()
    private var entries: MutableMap<String, Pair<Boolean, Long>>? = null

    suspend fun get(slug: String): Boolean? = lock.withLock {
        val (usable, checkedAt) = load()[slug] ?: return@withLock null
        usable.takeIf { clock() - checkedAt < TTL_MS }
    }

    suspend fun put(slug: String, usable: Boolean) = lock.withLock {
        val all = load()
        all[slug] = usable to clock()
        runCatching {
            file.parentFile?.mkdirs()
            val json = JSONObject()
            all.forEach { (key, value) -> json.put(key, JSONObject().put("usable", value.first).put("at", value.second)) }
            file.writeText(json.toString())
        }
    }

    private fun load(): MutableMap<String, Pair<Boolean, Long>> = entries ?: runCatching {
        val json = JSONObject(file.readText())
        json.keys().asSequence().associateWithTo(mutableMapOf()) { key ->
            val row = json.getJSONObject(key)
            row.getBoolean("usable") to row.getLong("at")
        }
    }.getOrElse { mutableMapOf() }.also { entries = it }

    companion object {
        const val TTL_MS = 3L * 24 * 60 * 60 * 1000
    }
}

/**
 * A collection is shown once one of its models can be opened and downloaded — the same
 * rule, over the same first [MODELS_CHECKED] models, that the collection screen uses.
 * Checking stops at the first such model, and repositories that look runnable go first.
 */
class CollectionVerifier(
    private val cache: CollectionVerificationCache,
    private val loadModelIds: suspend (String) -> List<String>,
    private val isEligible: suspend (String) -> Boolean,
) {
    /** True or false once known; null when the network failed and the answer is still unknown. */
    suspend fun verify(collection: ModelCollection): Boolean? {
        if (collection.modelIds.isEmpty()) return false
        cache.get(collection.slug)?.let { return it }
        return try {
            val candidates = loadModelIds(collection.slug).take(MODELS_CHECKED)
                .sortedByDescending(::looksRunnable)
            val usable = candidates.any { isEligible(it) }
            cache.put(collection.slug, usable)
            usable
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private fun looksRunnable(modelId: String): Boolean {
        val name = modelId.lowercase()
        return RUNNABLE_HINTS.any { it in name }
    }

    companion object {
        const val MODELS_CHECKED = 20
        private val RUNNABLE_HINTS = listOf("gguf", "litert", "litertlm", "-task", "mediapipe")
    }
}

/** Publishers whose collections are most useful on a phone, shown a few at a time. */
object CollectionCatalog {
    const val OWNERS_PER_PAGE = 4
    const val COLLECTIONS_PER_OWNER = 8

    private val OWNERS = listOf(
        "litert-community", "google", "LiquidAI", "Qwen",
        "HuggingFaceTB", "unsloth", "microsoft", "meta-llama",
        "ibm-granite", "mistralai", "deepseek-ai", "nvidia",
        "allenai", "ggml-org", "lmstudio-community", "apple",
    )

    val pageCount: Int = (OWNERS.size + OWNERS_PER_PAGE - 1) / OWNERS_PER_PAGE

    fun owners(page: Int): List<String> = OWNERS.drop(page * OWNERS_PER_PAGE).take(OWNERS_PER_PAGE)

    fun hasMore(page: Int): Boolean = page + 1 < pageCount
}
