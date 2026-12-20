package com.ai.tinymodels.data.games

import com.ai.tinymodels.domain.games.GameServerBusy
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.XoModelLoadFailed
import com.ai.tinymodels.feature.server.AppServerController
import com.ai.tinymodels.feature.server.ServerModelUnavailable
import com.ai.tinymodels.feature.server.ServerQueueFull
import com.ai.tinymodels.feature.server.ServerDispatch
import com.ai.tinymodels.feature.server.ServerState
import com.ai.tinymodels.feature.server.ServerTurnSource
import java.io.File

internal data class GameServerTarget(val model: GameModelFile, val file: File)

internal fun ServerState.managesGameModel(): Boolean =
    this !is ServerState.Failed && this != ServerState.Idle

/** Never use a remembered game file to choose weights while the listener owns the engine. */
internal object GameServerRoute {
    val managed get() = ServerDispatch.state.value != null || AppServerController.state.value.managesGameModel()
    // A shared turn can wait behind an API/manual model swap even while no weights are resident.
    // This is different from startup or stopping, when no new local work should enter.
    val canServe get(): Boolean {
        val route = ServerDispatch.state.value ?: return false
        val state = AppServerController.state.value
        if (state == ServerState.Starting || state == ServerState.Connecting || state == ServerState.Stopping) return false
        return route.model != null || route.active == ServerTurnSource.API || route.active == ServerTurnSource.SWITCH
    }
    suspend fun <T> turn(onQueued: (Boolean) -> Unit, body: suspend (GameServerTarget?) -> T): T =
        try {
            ServerDispatch.local(ServerTurnSource.GAME, onQueued) { active ->
                body(active?.let { GameServerTarget(GameModelFile(it.file.modelId, it.file.fileName), File(it.path)) })
            }
        } catch (_: ServerQueueFull) {
            throw GameServerBusy()
        } catch (_: ServerModelUnavailable) {
            throw XoModelLoadFailed()
        }
}
