package com.ai.tinymodels.feature.server

import android.os.SystemClock
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.ai.tinymodels.core.ui.theme.colorSchemeFor
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFormat

@Preview(name = "App Server · Portrait setup", widthDp = 390, heightDp = 830, showBackground = true)
@Composable
private fun PortraitServerSetup() {
    MaterialTheme(colorScheme = colorSchemeFor(AppTheme.GITHUB, darkTheme = false)) {
        PreviewServerPanel(ServerState.Idle)
    }
}

@Preview(name = "App Server · Landscape switching", widthDp = 860, heightDp = 430, showBackground = true)
@Composable
private fun LandscapeServerSwitching() {
    MaterialTheme(colorScheme = colorSchemeFor(AppTheme.NORD, darkTheme = true)) {
        PreviewServerPanel(
            previewRunning(),
            ServerRouteSnapshot(null, ServerTurnSource.API, 2,
                ServerModelTransition.Loading(previewQwen, ServerSwitchOrigin.API)),
        )
    }
}

@Preview(name = "App Server · Large type recovery", widthDp = 390, heightDp = 830, fontScale = 1.6f, showBackground = true)
@Composable
private fun LargeFontServerRecovery() {
    MaterialTheme {
        PreviewServerPanel(
            previewRunning(),
            ServerRouteSnapshot(null, null, 0, ServerModelTransition.Failed(previewQwen, ServerSwitchOrigin.SCREEN)),
        )
    }
}

/** The panel's inspection-mode branch omits the native ad slot, matching a real no-fill layout. */
@Composable
private fun PreviewServerPanel(state: ServerState, route: ServerRouteSnapshot? = null) {
    ServerPanel(
        models = listOf(previewGemma, previewQwen), state = state, route = route, waiting = false,
        wifiDenied = false, onBack = {}, onBrowseModels = {}, onStop = {}, onStart = { _, _, _ -> },
    )
}

private fun previewRunning() = ServerState.Running(
    "http://192.0.2.42:8080/v1", "", "", ServerAccess.WIFI,
    SystemClock.elapsedRealtime() + 24 * 60_000L + 18_000,
)

private val previewGemma = previewModel("Gemma 3 1B", "gemma-3-1b-Q4_K_M.gguf")
private val previewQwen = previewModel("Qwen 2.5 1.5B", "qwen2.5-1.5b-Q4_K_M.gguf")

private fun previewModel(title: String, file: String) = ServerModel(
    DownloadedModelFile(
        modelId = "preview/${file.substringBefore(".gguf")}", fileName = file,
        status = FileDownloadStatus.DOWNLOADED, sizeBytes = 898_000_000, localPath = "/models",
        error = null, format = ModelFormat.GGUF,
    ),
    path = "/models/$file", embeddedTitle = title,
)
