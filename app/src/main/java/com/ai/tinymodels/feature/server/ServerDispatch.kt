package com.ai.tinymodels.feature.server

import com.ai.tinymodels.core.inference.ServerLocalPermit
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

internal enum class ServerSwitchOrigin { SCREEN, API }

internal sealed interface ServerModelTransition {
    val model: ServerModel
    val origin: ServerSwitchOrigin

    data class Loading(override val model: ServerModel, override val origin: ServerSwitchOrigin) : ServerModelTransition
    data class Failed(override val model: ServerModel, override val origin: ServerSwitchOrigin) : ServerModelTransition
}

internal sealed interface ServerSwitchOutcome {
    data object Success : ServerSwitchOutcome
    data object AlreadyActive : ServerSwitchOutcome
    data object Busy : ServerSwitchOutcome
    data object Unavailable : ServerSwitchOutcome
    data class LoadFailed(val model: ServerModel) : ServerSwitchOutcome
}

internal data class ServerRouteSnapshot(
    val model: ServerModel?,
    val active: ServerTurnSource?,
    val waiting: Int,
    val transition: ServerModelTransition? = null,
)
internal class ServerModelUnavailable : IllegalStateException("No server model is available.")

/** How a picture gets the engine for one turn, and how the server gets it back. */
internal class EngineLoan(val free: suspend () -> Boolean, val takeBack: suspend () -> Unit)

internal class ServerRoute(
    private val owner: Any,
    initial: ServerModel,
    val turns: ServerTurnQueue,
    private val switchScope: CoroutineScope? = null,
    private val loan: EngineLoan? = null,
    private val load: suspend (ServerModel) -> Unit,
) {
    private data class Selection(
        val model: ServerModel? = null,
        val transition: ServerModelTransition? = null,
        val closed: Boolean = false,
    )

    private val selectionLock = Any()
    @Volatile private var selection = Selection(model = initial)

    internal var onModelChange: (ServerModel?) -> Unit = {}

    init { turns.onChange = { ServerDispatch.refresh(this) } }

    internal fun snapshot(): ServerRouteSnapshot {
        val state = selection
        val occupancy = turns.occupancy
        return ServerRouteSnapshot(state.model, occupancy.active, occupancy.waiting, state.transition)
    }

    internal fun visibleSnapshot(): ServerRouteSnapshot? =
        snapshot().takeUnless { selection.closed }

    /** Only an admitted API or manual turn can move the engine to a different file. */
    suspend fun select(model: ServerModel, origin: ServerSwitchOrigin = ServerSwitchOrigin.API): ServerSwitchOutcome {
        synchronized(selectionLock) {
            if (selection.closed) throw ServerSharingEnded()
            val previous = selection.model
            if (previous?.path == model.path && previous.id == model.id) return ServerSwitchOutcome.AlreadyActive
            publish(Selection(transition = ServerModelTransition.Loading(model, origin)))
        }
        try {
            load(model)
        } catch (cancelled: CancellationException) {
            // An API client leaving isn't a model failure. Its load still drains in the
            // service before this turn releases its place; another API turn may retry it.
            synchronized(selectionLock) { if (!selection.closed) publish(Selection()) }
            throw cancelled
        } catch (_: Exception) {
            synchronized(selectionLock) {
                if (selection.closed) throw ServerSharingEnded()
                publish(Selection(transition = ServerModelTransition.Failed(model, origin)))
            }
            throw ServerModelUnavailable()
        }
        synchronized(selectionLock) {
            if (selection.closed) throw ServerSharingEnded()
            publish(Selection(model = model))
        }
        return ServerSwitchOutcome.Success
    }

    suspend fun trySwitch(model: ServerModel): ServerSwitchOutcome = try {
        turns.run(ServerTurnSource.SWITCH, idleOnly = true) { select(model, ServerSwitchOrigin.SCREEN) }
    } catch (_: ServerNotIdle) {
        ServerSwitchOutcome.Busy
    } catch (_: ServerSharingEnded) {
        ServerSwitchOutcome.Unavailable
    } catch (_: ServerModelUnavailable) {
        ServerSwitchOutcome.LoadFailed(model)
    }

    // The service owns an admitted switch, not the screen's coroutine. Leaving
    // Server Detail cancels only its wait for the outcome, not the native load.
    suspend fun requestSwitch(model: ServerModel): ServerSwitchOutcome =
        switchScope?.async { trySwitch(model) }?.await() ?: trySwitch(model)

    suspend fun <T> local(source: ServerTurnSource, onQueued: (Boolean) -> Unit, block: suspend (ServerModel?) -> T): T =
        turns.run(source, onQueued = onQueued) {
            val model = selection.model ?: throw ServerModelUnavailable()
            val permit = ServerLocalPermit(owner)
            try { withContext(permit) { block(model) } } finally { permit.expire() }
        }

    suspend fun <T> picture(onQueued: (Boolean) -> Unit, paint: suspend () -> T): T =
        turns.run(ServerTurnSource.IMAGE, onQueued = onQueued) { lend(paint) }

    /**
     * Two models never share the memory: the text model leaves for one picture and returns before the next turn.
     * Only for work that already has its turn.
     */
    suspend fun <T> lend(paint: suspend () -> T): T {
        val loan = loan ?: throw ServerModelUnavailable()
        val model = selection.model
        try {
            if (!loan.free()) throw ServerModelUnavailable()
            return paint()
        } finally {
            withContext(NonCancellable) {
                loan.takeBack()
                if (model != null && !selection.closed) try {
                    load(model)
                } catch (_: Exception) {
                    synchronized(selectionLock) {
                        if (!selection.closed) publish(Selection(transition = ServerModelTransition.Failed(model, ServerSwitchOrigin.SCREEN)))
                    }
                }
            }
        }
    }

    fun close() {
        synchronized(selectionLock) { publish(Selection(closed = true)) }
        turns.close()
    }

    private fun publish(next: Selection) {
        val old = selection
        selection = next
        if (old.model != next.model) onModelChange(next.model)
        ServerDispatch.refresh(this)
    }
}

/** Process-local facade. Never stores prompts, tools, native conversations, or credentials. */
internal object ServerDispatch {
    private val mutable = MutableStateFlow<ServerRouteSnapshot?>(null)
    val state = mutable.asStateFlow()
    @Volatile private var current: ServerRoute? = null

    @Synchronized fun install(route: ServerRoute) {
        check(current == null)
        current = route
        mutable.value = route.visibleSnapshot()
    }
    @Synchronized fun remove(route: ServerRoute) {
        if (current !== route) return
        current = null
        mutable.value = null
    }
    @Synchronized internal fun refresh(route: ServerRoute) {
        if (current === route) mutable.value = route.visibleSnapshot()
    }

    suspend fun <T> local(source: ServerTurnSource, onQueued: (Boolean) -> Unit = {}, block: suspend (ServerModel?) -> T): T {
        require(source == ServerTurnSource.CHAT || source == ServerTurnSource.VOICE || source == ServerTurnSource.GAME)
        val controller = AppServerController.state.value
        if (controller.ownsRuntime && controller !is ServerState.Running) throw ServerModelUnavailable()
        val route = current ?: return if (controller is ServerState.Running) throw ServerModelUnavailable() else block(null)
        return route.local(source, onQueued, block)
    }

    /** One picture of Image Studio. While the server runs it waits for its turn like a chat does. */
    suspend fun <T> picture(onQueued: (Boolean) -> Unit = {}, paint: suspend () -> T): T {
        val route = current ?: return if (AppServerController.state.value.ownsRuntime) throw ServerModelUnavailable() else paint()
        return route.picture(onQueued, paint)
    }

    suspend fun switch(model: ServerModel): ServerSwitchOutcome {
        if (AppServerController.state.value !is ServerState.Running) return ServerSwitchOutcome.Unavailable
        return current?.requestSwitch(model) ?: ServerSwitchOutcome.Unavailable
    }
}
