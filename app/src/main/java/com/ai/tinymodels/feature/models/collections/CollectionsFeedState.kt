package com.ai.tinymodels.feature.models.collections

import com.ai.tinymodels.core.common.AppError
import com.ai.tinymodels.domain.model.ModelCollection

/** What the Collections screen shows as a whole. */
sealed interface CollectionsPhase {
    /** Nothing to show yet: a page or its checks are still running. */
    data object Loading : CollectionsPhase

    /** At least one collection is confirmed; more may still arrive. */
    data object Content : CollectionsPhase

    /** Every publisher was checked and none has a collection with a model for this phone. */
    data object Empty : CollectionsPhase

    /** The initial automatic scan found nothing; the next page requires a tap. */
    data object AwaitingMore : CollectionsPhase

    /** Nothing to show because the network failed; [error] is null when only the checks failed. */
    data class Failed(val error: AppError?) : CollectionsPhase
}

/** One publisher's confirmed collections, in catalog order. */
data class CollectionSection(val owner: String, val collections: List<ModelCollection>)

/**
 * The Collections feed as pure state. Pages of candidate collections arrive in catalog
 * order and each is checked once; only those confirmed to have a model this phone can
 * run are shown, always in catalog order whatever order their checks finish in.
 */
data class CollectionsFeedState(
    val candidates: List<Candidate> = emptyList(),
    val nextPage: Int = 0,
    val checkedPublishers: Int = 0,
    val hasMore: Boolean = true,
    val loadingPage: Boolean = false,
    val pageError: AppError? = null,
    val automaticBudgetExhausted: Boolean = false,
    val rateLimitPauseSeconds: Int? = null,
) {
    enum class Check { PENDING, USABLE, UNUSABLE, UNKNOWN }

    data class Candidate(val collection: ModelCollection, val check: Check = Check.PENDING)

    /** Confirmed collections, in catalog order. */
    val collections: List<ModelCollection> = candidates.inState(Check.USABLE)

    val sections: List<CollectionSection> =
        collections.groupBy { it.owner }.map { (owner, owned) -> CollectionSection(owner, owned) }

    /** Collections waiting for their check, in catalog order. */
    val pending: List<ModelCollection> = candidates.inState(Check.PENDING)

    /** Collections whose check failed on the network: hidden, counted, and retried on request. */
    val unchecked: List<ModelCollection> = candidates.inState(Check.UNKNOWN)

    val phase: CollectionsPhase = when {
        collections.isNotEmpty() -> CollectionsPhase.Content
        loadingPage || pending.isNotEmpty() -> CollectionsPhase.Loading
        pageError != null -> CollectionsPhase.Failed(pageError)
        hasMore && (nextPage >= AUTO_PAGE_LIMIT || automaticBudgetExhausted) -> CollectionsPhase.AwaitingMore
        unchecked.isNotEmpty() -> CollectionsPhase.Failed(null)
        hasMore -> CollectionsPhase.Loading
        else -> CollectionsPhase.Empty
    }

    private val showingContent: Boolean get() = phase == CollectionsPhase.Content

    /** Collections are listed while others are still being checked. */
    val checkingMore: Boolean = showingContent && pending.isNotEmpty()

    /** The next page is loading below collections already listed. */
    val loadingMore: Boolean = showingContent && loadingPage

    val canLoadMore: Boolean = (showingContent || phase == CollectionsPhase.AwaitingMore) &&
        hasMore && !loadingPage && pageError == null && pending.isEmpty()

    /** Loading the next page failed below collections already listed. */
    val loadMoreFailed: Boolean = showingContent && pageError != null

    /**
     * Nothing to show and nothing left to wait for, yet more publishers remain: load the
     * next page without asking, so a page with no usable collection never reads as empty.
     */
    val needsNextPage: Boolean = !automaticBudgetExhausted && nextPage < AUTO_PAGE_LIMIT && collections.isEmpty() && hasMore && !loadingPage &&
        pageError == null && pending.isEmpty() && unchecked.isEmpty()

    fun pageRequested(): CollectionsFeedState = copy(loadingPage = true, pageError = null)

    /** Adds [page]'s collections to check; one already listed on an earlier page is skipped. */
    fun pageLoaded(
        page: Int,
        collections: List<ModelCollection>,
        hasMore: Boolean,
        checkedPublishers: Int = 0,
    ): CollectionsFeedState {
        val known = candidates.mapTo(HashSet()) { it.collection.slug }
        val added = collections.filter { known.add(it.slug) }.map { Candidate(it) }
        return copy(
            candidates = candidates + added,
            nextPage = page + 1,
            checkedPublishers = this.checkedPublishers + checkedPublishers,
            hasMore = hasMore,
            loadingPage = false,
            pageError = null,
        )
    }

    fun pageFailed(error: AppError): CollectionsFeedState = copy(loadingPage = false, pageError = error)

    /** Records a check: [usable] is null when the network failed and the answer is unknown. */
    fun checked(slug: String, usable: Boolean?): CollectionsFeedState {
        val result = when (usable) {
            true -> Check.USABLE
            false -> Check.UNUSABLE
            null -> Check.UNKNOWN
        }
        return copy(
            candidates = candidates.map { candidate ->
                if (candidate.collection.slug == slug && candidate.check == Check.PENDING) {
                    candidate.copy(check = result)
                } else {
                    candidate
                }
            }
        )
    }

    /** Puts every unknown collection back in line for another check. */
    fun retryingUnchecked(): CollectionsFeedState = copy(
        candidates = candidates.map { candidate ->
            if (candidate.check == Check.UNKNOWN) candidate.copy(check = Check.PENDING) else candidate
        }
    )

    private companion object {
        const val AUTO_PAGE_LIMIT = 2
    }

    private fun List<Candidate>.inState(check: Check): List<ModelCollection> =
        filter { it.check == check }.map { it.collection }
}
