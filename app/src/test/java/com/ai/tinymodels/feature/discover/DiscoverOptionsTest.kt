package com.ai.tinymodels.feature.discover

import com.ai.tinymodels.data.discover.PaperEdition
import java.time.LocalDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverOptionsTest {
    @Test fun paperDotsFollowEditionFilterAndSort() {
        assertFalse(DiscoverOptions.papersFiltered(PaperEdition.Latest, PaperFilter.ALL))
        assertTrue(DiscoverOptions.papersFiltered(PaperEdition.Trending, PaperFilter.ALL))
        assertTrue(DiscoverOptions.papersFiltered(PaperEdition.OnDate(LocalDate.of(2026, 12, 1)), PaperFilter.ALL))
        assertTrue(DiscoverOptions.papersFiltered(PaperEdition.Latest, PaperFilter.WITH_CODE))
        assertFalse(DiscoverOptions.papersSorted(PaperSort.DEFAULT))
        assertTrue(DiscoverOptions.papersSorted(PaperSort.UPVOTES))
    }

    @Test fun blogDotsFollowCategoryTagAndOrder() {
        assertFalse(DiscoverOptions.blogsFiltered(BlogCategory.ALL, ""))
        assertTrue(DiscoverOptions.blogsFiltered(BlogCategory.CHANGELOG, ""))
        assertTrue(DiscoverOptions.blogsFiltered(BlogCategory.ALL, "llm"))
        assertFalse(DiscoverOptions.blogsSorted(oldestFirst = false))
        assertTrue(DiscoverOptions.blogsSorted(oldestFirst = true))
    }
}
