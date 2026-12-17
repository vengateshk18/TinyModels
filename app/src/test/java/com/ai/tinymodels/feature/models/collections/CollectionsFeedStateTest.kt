package com.ai.tinymodels.feature.models.collections

import com.ai.tinymodels.core.common.AppError
import com.ai.tinymodels.domain.model.ModelCollection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionsFeedStateTest {

    private fun collection(slug: String) =
        ModelCollection(slug = slug, title = slug, description = "", owner = slug.substringBefore('/'), modelIds = listOf("m/1"))

    private val a = collection("google/a")
    private val b = collection("google/b")
    private val c = collection("Qwen/c")

    private fun firstPage(vararg collections: ModelCollection, hasMore: Boolean = true) =
        CollectionsFeedState().pageRequested().pageLoaded(0, collections.toList(), hasMore)

    @Test
    fun `starts loading and asks for the first page`() {
        val state = CollectionsFeedState()

        assertEquals(CollectionsPhase.Loading, state.phase)
        assertTrue(state.needsNextPage)
        assertEquals(0, state.nextPage)
    }

    @Test
    fun `stays loading until the first collection is confirmed`() {
        val requested = CollectionsFeedState().pageRequested()
        assertEquals(CollectionsPhase.Loading, requested.phase)
        assertFalse(requested.needsNextPage)

        val loaded = requested.pageLoaded(0, listOf(a, b), hasMore = true)
        assertEquals(CollectionsPhase.Loading, loaded.phase)
        assertEquals(listOf(a, b), loaded.pending)

        val confirmed = loaded.checked(b.slug, true)
        assertEquals(CollectionsPhase.Content, confirmed.phase)
        assertEquals(listOf(b), confirmed.collections)
    }

    @Test
    fun `confirmed collections keep catalog order whatever order the checks finish in`() {
        val state = firstPage(a, b, c)
            .checked(c.slug, true)
            .checked(a.slug, true)
            .checked(b.slug, false)

        assertEquals(listOf(a, c), state.collections)
        assertTrue(state.pending.isEmpty())
    }

    @Test
    fun `collections are grouped by publisher in catalog order`() {
        val state = firstPage(a, b, c)
            .checked(a.slug, true)
            .checked(b.slug, true)
            .checked(c.slug, true)

        assertEquals(
            listOf(CollectionSection("google", listOf(a, b)), CollectionSection("Qwen", listOf(c))),
            state.sections
        )
    }

    @Test
    fun `checking more shows while collections are listed and others are still pending`() {
        val listed = firstPage(a, b).checked(a.slug, true)
        assertTrue(listed.checkingMore)

        assertFalse(listed.checked(b.slug, false).checkingMore)
        assertFalse(firstPage(a, b).checkingMore)
    }

    @Test
    fun `unknown results are hidden, counted and checked again on retry`() {
        val state = firstPage(a, b, c)
            .checked(a.slug, null)
            .checked(b.slug, true)
            .checked(c.slug, null)

        assertEquals(listOf(b), state.collections)
        assertEquals(listOf(a, c), state.unchecked)

        val retrying = state.retryingUnchecked()
        assertEquals(listOf(a, c), retrying.pending)
        assertTrue(retrying.unchecked.isEmpty())
        assertEquals(listOf(b, c), retrying.checked(c.slug, true).collections)
    }

    @Test
    fun `empty once every publisher is checked and nothing is usable`() {
        val state = firstPage(a, hasMore = false).checked(a.slug, false)

        assertEquals(CollectionsPhase.Empty, state.phase)
        assertFalse(state.needsNextPage)
    }

    @Test
    fun `a page with nothing usable moves on to the next page by itself`() {
        val state = firstPage(a, hasMore = true).checked(a.slug, false)

        assertEquals(CollectionsPhase.Loading, state.phase)
        assertTrue(state.needsNextPage)
        assertEquals(1, state.nextPage)
    }

    @Test
    fun `a failed first page is a failure that a retry clears`() {
        val failed = CollectionsFeedState().pageRequested().pageFailed(AppError.NoConnection())

        assertEquals(CollectionsPhase.Failed(AppError.NoConnection()), failed.phase)
        assertFalse(failed.needsNextPage)
        assertEquals(0, failed.nextPage)
        assertEquals(CollectionsPhase.Loading, failed.pageRequested().phase)
    }

    @Test
    fun `nothing shown because every check failed is a failure without an error`() {
        val state = firstPage(a, hasMore = true).checked(a.slug, null)

        assertEquals(CollectionsPhase.Failed(null), state.phase)
        assertFalse(state.needsNextPage)
    }

    @Test
    fun `load more is offered while more publishers remain`() {
        val listed = firstPage(a, hasMore = true).checked(a.slug, true)
        assertTrue(listed.canLoadMore)

        val loading = listed.pageRequested()
        assertFalse(loading.canLoadMore)
        assertTrue(loading.loadingMore)

        val last = loading.pageLoaded(1, listOf(c), hasMore = false)
        assertFalse(last.canLoadMore)
        assertFalse(last.loadingMore)
        assertEquals(2, last.nextPage)
    }

    @Test
    fun `a failed load more keeps the list and offers a retry`() {
        val state = firstPage(a).checked(a.slug, true).pageRequested().pageFailed(AppError.Timeout())

        assertEquals(CollectionsPhase.Content, state.phase)
        assertEquals(listOf(a), state.collections)
        assertTrue(state.loadMoreFailed)
        assertFalse(state.canLoadMore)
        assertFalse(state.pageRequested().loadMoreFailed)
    }

    @Test
    fun `a collection listed on two pages is checked once`() {
        val state = firstPage(a).pageRequested().pageLoaded(1, listOf(a, c), hasMore = true)

        assertEquals(listOf(a, c), state.pending)
    }

    @Test
    fun `a result is only applied to a collection waiting for one`() {
        val state = firstPage(a).checked(a.slug, true).checked(a.slug, null)

        assertEquals(listOf(a), state.collections)
        assertTrue(state.unchecked.isEmpty())
    }
}
