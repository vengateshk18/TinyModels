package com.ai.tinymodels.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectivityMonitorTest {
    private val manager = mockk<ConnectivityManager>()
    private val callback = slot<ConnectivityManager.NetworkCallback>()
    private val wifi = mockk<Network>()
    private val mobile = mockk<Network>()

    private fun monitor(): ConnectivityMonitor {
        val context = mockk<Context>()
        every { context.getSystemService(Context.CONNECTIVITY_SERVICE) } returns manager
        // Android may still report the old network while it tells that it is gone.
        every { manager.activeNetwork } returns wifi
        every { manager.getNetworkCapabilities(any()) } returns mockk<NetworkCapabilities> { every { hasCapability(any()) } returns true }
        every { manager.registerDefaultNetworkCallback(capture(callback)) } just runs
        return ConnectivityMonitor(context)
    }

    @Test
    fun `losing the connection is noticed even while Android still names the old network`() {
        val monitor = monitor()
        callback.captured.onAvailable(wifi)
        assertTrue(monitor.isOnline.value)
        callback.captured.onLost(wifi)
        assertFalse(monitor.isOnline.value)
        callback.captured.onAvailable(wifi)
        assertTrue(monitor.isOnline.value)
    }

    @Test
    fun `changing from wifi to mobile stays online`() {
        val monitor = monitor()
        callback.captured.onAvailable(wifi)
        callback.captured.onAvailable(mobile)
        callback.captured.onLost(wifi)
        assertTrue(monitor.isOnline.value)
    }
}
