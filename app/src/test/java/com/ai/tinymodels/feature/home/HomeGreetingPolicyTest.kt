package com.ai.tinymodels.feature.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeGreetingPolicyTest {

    @Test
    fun `morning runs from five to eleven`() {
        assertEquals(HomeGreeting.MORNING, HomeGreetingPolicy.forHour(5))
        assertEquals(HomeGreeting.MORNING, HomeGreetingPolicy.forHour(11))
    }

    @Test
    fun `afternoon runs from noon to four`() {
        assertEquals(HomeGreeting.AFTERNOON, HomeGreetingPolicy.forHour(12))
        assertEquals(HomeGreeting.AFTERNOON, HomeGreetingPolicy.forHour(16))
    }

    @Test
    fun `evening runs from five to nine`() {
        assertEquals(HomeGreeting.EVENING, HomeGreetingPolicy.forHour(17))
        assertEquals(HomeGreeting.EVENING, HomeGreetingPolicy.forHour(21))
    }

    @Test
    fun `night covers the rest of the day`() {
        assertEquals(HomeGreeting.NIGHT, HomeGreetingPolicy.forHour(0))
        assertEquals(HomeGreeting.NIGHT, HomeGreetingPolicy.forHour(4))
        assertEquals(HomeGreeting.NIGHT, HomeGreetingPolicy.forHour(22))
        assertEquals(HomeGreeting.NIGHT, HomeGreetingPolicy.forHour(23))
    }
}
