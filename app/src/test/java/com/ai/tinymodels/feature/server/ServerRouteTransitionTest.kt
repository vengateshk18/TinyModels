package com.ai.tinymodels.feature.server

import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerRouteTransitionTest {
    private val first = model("old-model")
    private val target = model("next-model")

    @Test fun manualAndApiTurnsExposeTheTargetBeforeWeightsAreReady() = runBlocking {
        for (source in listOf(ServerTurnSource.SWITCH, ServerTurnSource.API)) {
            val started = CompletableDeferred<Unit>()
            val finish = CompletableDeferred<Unit>()
            val route = ServerRoute(Any(), first, ServerTurnQueue()) { started.complete(Unit); finish.await() }
            val job = async {
                if (source == ServerTurnSource.SWITCH) route.trySwitch(target)
                else route.turns.run(source) { route.select(target) }
            }
            try {
                started.await()
                assertEquals(source, route.snapshot().active)
                assertNull(route.snapshot().model)
                val origin = if (source == ServerTurnSource.API) ServerSwitchOrigin.API else ServerSwitchOrigin.SCREEN
                assertEquals(ServerModelTransition.Loading(target, origin), route.snapshot().transition)
                finish.complete(Unit)
                job.await()
                assertEquals(target, route.snapshot().model)
            } finally { job.cancelAndJoin() }
        }
    }

    @Test fun failedTargetSurvivesTheTurnAndCanBeRetriedOrReplacedByApi() = runBlocking {
        var attempts = 0
        val route = ServerRoute(Any(), first, ServerTurnQueue()) {
            if (it == target && ++attempts % 2 != 0) throw ServerModelUnavailable()
        }
        assertEquals(ServerSwitchOutcome.LoadFailed(target), route.trySwitch(target))
        assertNull(route.snapshot().model)
        assertEquals(ServerModelTransition.Failed(target, ServerSwitchOrigin.SCREEN), route.snapshot().transition)
        assertEquals(ServerSwitchOutcome.Success, route.trySwitch(target))
        assertEquals(target, route.snapshot().model)
        assertNull(route.snapshot().transition)
        route.trySwitch(first)
        route.trySwitch(target)
        assertNull(route.snapshot().model)
        route.turns.run(ServerTurnSource.API) { route.select(first) }
        assertEquals(first, route.snapshot().model)
        assertEquals(3, attempts)
        assertNull(route.snapshot().transition)
    }

    @Test fun sameModelDoesNotLoadAgainAndBusySwitchDoesNotChangeSelection() = runBlocking {
        var loads = 0
        val route = ServerRoute(Any(), first, ServerTurnQueue()) { loads++ }
        assertEquals(ServerSwitchOutcome.AlreadyActive, route.trySwitch(first))
        route.turns.run(ServerTurnSource.API) {
            assertEquals(ServerSwitchOutcome.Busy, route.trySwitch(target))
            assertEquals(first, route.snapshot().model)
            assertNull(route.snapshot().transition)
        }
        assertEquals(0, loads)
        route.close()
        assertEquals(ServerSwitchOutcome.Unavailable, route.trySwitch(target))
    }

    @Test fun leavingScreenDoesNotCancelAnAdmittedManualSwitch() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val service = CoroutineScope(coroutineContext + SupervisorJob())
        val route = ServerRoute(Any(), first, ServerTurnQueue(), switchScope = service) {
            entered.complete(Unit)
            finish.await()
        }
        ServerDispatch.install(route)
        try {
            val uiRequest = async { route.requestSwitch(target) }
            entered.await()
            uiRequest.cancelAndJoin()
            assertEquals(ServerModelTransition.Loading(target, ServerSwitchOrigin.SCREEN), ServerDispatch.state.value?.transition)
            finish.complete(Unit)
            assertEquals(target, withTimeout(1_000) { ServerDispatch.state.first { it?.model == target } }?.model)
        } finally {
            route.close()
            route.turns.awaitDrained()
            ServerDispatch.remove(route)
            service.cancel()
        }
    }

    @Test fun stopImmediatelyClearsTransitionWhileAnOldNativeLoadDrains() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val route = ServerRoute(Any(), first, ServerTurnQueue()) {
            withContext(NonCancellable) { entered.complete(Unit); finish.await() }
        }
        ServerDispatch.install(route)
        val job = async { route.trySwitch(target) }
        try {
            entered.await()
            route.close()
            assertNull(ServerDispatch.state.value)
            assertNull(route.snapshot().model)
        } finally {
            finish.complete(Unit)
            job.cancelAndJoin()
            route.turns.awaitDrained()
            ServerDispatch.remove(route)
        }
    }

    private fun model(name: String) = ServerModel(
        DownloadedModelFile("repo/$name", "$name.litertlm", FileDownloadStatus.DOWNLOADED, 10L, "/tmp", null),
        "/tmp/$name.litertlm",
    )
}
