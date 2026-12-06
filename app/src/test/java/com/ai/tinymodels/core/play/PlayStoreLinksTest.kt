package com.ai.tinymodels.core.play

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayStoreLinksTest {

    @Test
    fun `listing url points at the app's own package`() {
        assertEquals(
            "https://play.google.com/store/apps/details?id=com.ai.tinymodels",
            PlayStoreLinks.listingUrl("com.ai.tinymodels")
        )
    }
}
