package com.ai.tinymodels.data.imagegen.hub

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HubImageProbeBudgetTest {
    @Test fun reservesBytesAndRequestSlotsBeforeDirectOrEscalatedRead() {
        val budget = HubImageProbeBudget(1024, 2)
        assertTrue(budget.claim(128))
        assertFalse(budget.claim(1024))
        assertTrue(budget.claim(512))
        assertFalse(budget.claim(128))
    }
}
