package com.ai.tinymodels.feature.server

/** A stale explicit choice must not silently expose a different model. */
internal fun selectedServerModel(models: List<ServerModel>, path: String?): ServerModel? =
    if (path == null) models.firstOrNull() else models.firstOrNull { it.path == path }

private val unsafeIdCharacters = Regex("[^A-Za-z0-9._-]+")

/** Expose one URL segment, never a local directory or repository path. */
internal fun serverModelId(fileName: String): String =
    fileName.substringAfterLast('/').substringBeforeLast('.')
        .replace(unsafeIdCharacters, "-").take(64).trim('.', '-', '_').ifEmpty { "model" }

internal fun serverCountdown(remainingMs: Long): String {
    val seconds = (remainingMs.coerceAtLeast(0L) + 999L) / 1_000L
    fun two(value: Long) = value.toString().padStart(2, '0')
    val hours = seconds / 3_600
    return (if (hours > 0) "$hours:" else "") + two(seconds / 60 % 60) + ":" + two(seconds % 60)
}

/** Internet sharing is deferred; restore only after separate-network device verification. */
internal const val SERVER_INTERNET_ENABLED = false

internal fun serverAccessModes(internetEnabled: Boolean = SERVER_INTERNET_ENABLED): List<ServerAccess> =
    ServerAccess.entries.filter { internetEnabled || it != ServerAccess.INTERNET }

internal fun ServerAccess.releasedAccess(internetEnabled: Boolean = SERVER_INTERNET_ENABLED): ServerAccess =
    if (!internetEnabled && this == ServerAccess.INTERNET) ServerAccess.PHONE else this

/** Android 17 requires a live LAN grant for inbound Wi-Fi connections only. */
internal fun allowedToShare(access: ServerAccess, api: Int, localNetworkGranted: Boolean): Boolean =
    access in serverAccessModes() && (access != ServerAccess.WIFI || api < 37 || localNetworkGranted)

internal enum class ServerDetailModelPhase {
    CATALOG, EMPTY, SETUP, STARTING, CONNECTING, READY, SWITCHING, LOAD_FAILED, NO_ACTIVE, STOPPING,
}

internal data class ServerDetailModel(
    val phase: ServerDetailModelPhase,
    val model: ServerModel?,
    val canPick: Boolean = false,
    val canRetry: Boolean = false,
)

internal fun serverDetailModel(
    state: ServerState,
    route: ServerRouteSnapshot?,
    catalog: List<ServerModel>?,
    selected: ServerModel?,
    startup: ServerModel?,
): ServerDetailModel {
    val hasModels = !catalog.isNullOrEmpty()
    return when (state) {
        ServerState.Starting -> ServerDetailModel(ServerDetailModelPhase.STARTING, startup ?: selected)
        ServerState.Connecting -> ServerDetailModel(ServerDetailModelPhase.CONNECTING, startup ?: selected)
        ServerState.Stopping -> ServerDetailModel(ServerDetailModelPhase.STOPPING, route?.model ?: startup)
        is ServerState.Running -> {
            val idle = route != null && route.active == null && route.waiting == 0
            when (val transition = route?.transition) {
                is ServerModelTransition.Loading ->
                    ServerDetailModel(ServerDetailModelPhase.SWITCHING, transition.model)
                is ServerModelTransition.Failed -> ServerDetailModel(
                    ServerDetailModelPhase.LOAD_FAILED,
                    transition.model, canPick = idle && hasModels,
                    canRetry = idle && catalog.orEmpty().any { it.id == transition.model.id && it.path == transition.model.path },
                )
                null -> ServerDetailModel(
                    if (route?.model == null) ServerDetailModelPhase.NO_ACTIVE else ServerDetailModelPhase.READY,
                    route?.model, canPick = idle && hasModels,
                )
            }
        }
        ServerState.Idle, is ServerState.Failed -> when {
            catalog == null -> ServerDetailModel(ServerDetailModelPhase.CATALOG, null)
            !hasModels -> ServerDetailModel(ServerDetailModelPhase.EMPTY, null)
            else -> ServerDetailModel(ServerDetailModelPhase.SETUP, selected, canPick = true)
        }
    }
}

internal enum class ServerHeroPhase { CATALOG, EMPTY, READY, LOADING, CONNECTING, LIVE, START_ERROR, STOPPING, STOPPED }
internal enum class ServerFooterAction { NONE, BROWSE, START, RETRY, STOP, STOPPING }
internal enum class ServerProgress { NONE, STATUS, MODEL }

internal data class ServerMotionPresentation(
    val hero: ServerHeroPhase,
    val action: ServerFooterAction,
    val model: Boolean = true,
    val access: Boolean = false,
    val connection: Boolean = false,
    val progress: ServerProgress = ServerProgress.NONE,
)

internal fun serverMotionPresentation(
    state: ServerState,
    model: ServerDetailModelPhase,
    wentLive: Boolean,
    accessDenied: Boolean,
): ServerMotionPresentation = when (state) {
    ServerState.Starting ->
        ServerMotionPresentation(ServerHeroPhase.LOADING, ServerFooterAction.STOP, progress = ServerProgress.STATUS)
    ServerState.Connecting ->
        ServerMotionPresentation(ServerHeroPhase.CONNECTING, ServerFooterAction.STOP, progress = ServerProgress.STATUS)
    ServerState.Stopping ->
        ServerMotionPresentation(ServerHeroPhase.STOPPING, ServerFooterAction.STOPPING, model = false, progress = ServerProgress.STATUS)
    is ServerState.Running ->
        ServerMotionPresentation(
            ServerHeroPhase.LIVE, ServerFooterAction.STOP, connection = true,
            progress = if (model == ServerDetailModelPhase.SWITCHING) ServerProgress.MODEL else ServerProgress.NONE,
        )
    ServerState.Idle, is ServerState.Failed -> when (model) {
        ServerDetailModelPhase.CATALOG ->
            ServerMotionPresentation(ServerHeroPhase.CATALOG, ServerFooterAction.NONE, model = false, progress = ServerProgress.STATUS)
        ServerDetailModelPhase.EMPTY ->
            ServerMotionPresentation(ServerHeroPhase.EMPTY, ServerFooterAction.BROWSE, model = false)
        else -> if (state is ServerState.Failed || accessDenied)
            ServerMotionPresentation(ServerHeroPhase.START_ERROR, ServerFooterAction.RETRY, access = true)
        else ServerMotionPresentation(
            if (wentLive) ServerHeroPhase.STOPPED else ServerHeroPhase.READY,
            ServerFooterAction.START, access = true,
        )
    }
}

internal fun useWideServerDetail(widthDp: Float, fontScale: Float): Boolean = widthDp >= 600f && fontScale <= 1.35f
