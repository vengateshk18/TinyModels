package com.ai.tinymodels.data.imagegen.collections

import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.network.HuggingFaceApi
import com.ai.tinymodels.core.network.NetworkErrorMapper
import com.ai.tinymodels.core.network.dto.ModelCollectionDtoParser
import com.ai.tinymodels.data.collections.CollectionRateLimit
import com.ai.tinymodels.data.collections.CollectionVerifier
import com.ai.tinymodels.data.imagegen.hub.HubImageDetails
import com.ai.tinymodels.data.imagegen.hub.HubImageRepository
import com.ai.tinymodels.domain.model.ModelCollection
import com.ai.tinymodels.feature.imagegen.explicitRequest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

data class ImageCollection(val collection: ModelCollection, val models: List<HubImageDetails>)

/**
 * Image model collections on Hugging Face. Anyone can publish one and many are adult or hold models far too
 * big for a phone, so the app opens a fixed set and checks every model in it like any other image model.
 */
@Singleton
class ImageCollectionRepository @Inject constructor(
    private val api: HuggingFaceApi,
    private val hub: HubImageRepository,
    private val dispatchers: DispatcherProvider,
) {
    /** Every collection that loads, in [SLUGS] order. Fails only when none does. */
    suspend fun all(): AppResult<List<ModelCollection>> = withContext(dispatchers.io) {
        AppResult.runCatching(errorMapper = NetworkErrorMapper::toAppError) {
            val outcomes = coroutineScope { SLUGS.map { slug -> async { attempt { fetch(slug) } } }.awaitAll() }
            if (outcomes.all { it.isFailure }) throw outcomes.first().exceptionOrNull()!!
            outcomes.mapNotNull { it.getOrNull() }.filterNot { explicitRequest(it.title) }
        }
    }

    /** Whether one of its models runs in Image Studio; null when the network failed before that was known. */
    suspend fun works(collection: ModelCollection): Boolean? = withContext(dispatchers.io) {
        var unknown = false
        for (id in collection.modelIds.take(CollectionVerifier.MODELS_CHECKED).sortedByDescending(::looksRight)) {
            val details = attempt { hub.details(id) }
            if (details.getOrNull()?.files?.isNotEmpty() == true) return@withContext true
            if (details.isFailure) unknown = true
        }
        if (unknown) null else false
    }

    suspend fun open(slug: String): AppResult<ImageCollection> = withContext(dispatchers.io) {
        AppResult.runCatching(errorMapper = NetworkErrorMapper::toAppError) {
            val collection = fetch(slug)
            val outcomes = coroutineScope {
                collection.modelIds.take(CollectionVerifier.MODELS_CHECKED).map { id -> async { attempt { hub.details(id) } } }.awaitAll()
            }
            val models = outcomes.mapNotNull { it.getOrNull() }.filter { it.files.isNotEmpty() }
            if (models.isEmpty()) outcomes.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }
            ImageCollection(collection, models)
        }
    }

    private suspend fun fetch(slug: String) =
        CollectionRateLimit.Shared.request { ModelCollectionDtoParser.parseCollection(api.getCollection(slug)) }

    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    private fun looksRight(id: String): Boolean = id.lowercase().let { name ->
        "gguf" in name && LIKELY.any { it in name } && UNLIKELY.none { it in name }
    }

    companion object {
        // Each was checked on 30 December 2026 to hold at least one model that runs in the app.
        internal val SLUGS = listOf(
            "second-state/stable-diffusion-models-677f9b3e01ac894463f4b326",
            "darkmaniac7/tokforge-image-models-android-6a2195edbecaee6d762b71b4",
            "gpustack-ai/image-672dafeb2fa0d02dbe2539a9",
            "decrevi/diffusion-69b1a59648c940a0df621886",
            "genai-archive/stable-diffusion-15-6719a26fe070d9e4ad67a033",
        )
        val OWNERS: List<String> = SLUGS.map { it.substringBefore('/') }.distinct()
        private val LIKELY = listOf("v1-5", "v1-4", "v-1-4", "sd15", "sd-1.5", "lcm", "dreamshaper")
        private val UNLIKELY = listOf("inpaint", "xl")
    }
}
