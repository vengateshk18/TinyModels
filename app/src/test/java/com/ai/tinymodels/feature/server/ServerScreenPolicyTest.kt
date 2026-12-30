package com.ai.tinymodels.feature.server

import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerScreenPolicyTest {
    private val tiny = modelFile("tiny.gguf")
    private val medium = modelFile("medium.gguf")

    @Test fun serverOpensTheSharedDownloadedFilePicker() {
        val screen = java.io.File("src/main/java/com/ai/tinymodels/feature/server/AppServerScreen.kt").readText()
        val picker = screen.substringAfter("if (pickerOpen &&")
        assertTrue("Server must open the shared model picker", "ModelFilePickerSheet(" in picker)
        assertTrue("Ignore presentation labels when selecting a variant",
            "it.file.modelId == modelId && it.file.fileName == fileName" in picker)
    }

    @Test fun defaultsToFirstAvailableModelButNeverSilentlySwitchesAChosenFile() {
        assertEquals(tiny, selectedServerModel(listOf(tiny, medium), null))
        assertEquals(medium, selectedServerModel(listOf(tiny, medium), medium.path))
        assertNull(selectedServerModel(listOf(tiny), medium.path))
        assertNull(selectedServerModel(emptyList(), null))
    }

    @Test fun onlyASingleSanitizedSegmentIsExposedToClients() {
        assertEquals("gemma.Q4", serverModelId("repo/quant/gemma.Q4.gguf"))
        assertEquals("My-Tiny-AI", serverModelId("My Tiny & AI.litertlm"))
        assertEquals("model", serverModelId("東京.gguf"))
        val longId = serverModelId("a".repeat(200) + ".gguf")
        assertTrue(longId.length in 1..64)
    }

    @Test fun cancelledPermissionCannotStartWifiSharingOnAndroid17() {
        assertFalse(allowedToShare(ServerAccess.WIFI, 37, localNetworkGranted = false))
        assertTrue(allowedToShare(ServerAccess.WIFI, 37, localNetworkGranted = true))
        assertTrue(allowedToShare(ServerAccess.WIFI, 36, localNetworkGranted = false))
        assertTrue(allowedToShare(ServerAccess.PHONE, 37, localNetworkGranted = false))
        assertFalse(allowedToShare(ServerAccess.INTERNET, 37, localNetworkGranted = false))
    }

    @Test fun distinctInstalledFilesWithTheSameNameGetDifferentPublicIds() {
        val a = modelFile("weights.gguf")
        val b = a.copy(file = a.file.copy(modelId = "other/model"), path = "/private/other/weights.gguf")
        assertTrue(a.id != b.id)
        assertTrue(a.id.matches(Regex("[A-Za-z0-9._-]+")))
        assertEquals(a.id, a.copy(path = "/another-device/weights.gguf").id)
    }
    @Test fun countdownRoundsUpWithoutGoingNegative() {
        assertEquals("30:00", serverCountdown(1_800_000))
        assertEquals("01:01", serverCountdown(60_010))
        assertEquals("00:01", serverCountdown(1))
        assertEquals("00:00", serverCountdown(-1))
    }
    @Test fun aLongSessionShowsHours() {
        assertEquals("1:00:00", serverCountdown(3_600_000))
        assertEquals("23:59:59", serverCountdown(86_399_000))
        assertEquals("59:59", serverCountdown(3_599_000))
    }
    @Test fun startingAndConnectingReferToTheProcessOwnedStartupModel() {
        val starting = serverDetailModel(ServerState.Starting, null, listOf(tiny, medium), tiny, medium)
        val connecting = serverDetailModel(ServerState.Connecting, null, listOf(tiny, medium), tiny, medium)
        assertEquals(ServerDetailModel(ServerDetailModelPhase.STARTING, medium), starting)
        assertEquals(ServerDetailModel(ServerDetailModelPhase.CONNECTING, medium), connecting)
    }

    @Test fun switchingNeverLooksReadyEvenWhenOtherRequestsQueue() {
        for (waiting in listOf(0, 1, 4)) {
            val snapshot = ServerRouteSnapshot(
                null, ServerTurnSource.API, waiting,
                ServerModelTransition.Loading(medium, ServerSwitchOrigin.API),
            )
            assertEquals(
                ServerDetailModel(ServerDetailModelPhase.SWITCHING, medium),
                serverDetailModel(running, snapshot, listOf(tiny, medium), tiny, null),
            )
        }
    }

    @Test fun failedModelCanBeRetriedOnlyWhileIdleAndStillDownloaded() {
        val failed = ServerRouteSnapshot(null, null, 0, ServerModelTransition.Failed(medium, ServerSwitchOrigin.SCREEN))
        assertEquals(
            ServerDetailModel(ServerDetailModelPhase.LOAD_FAILED, medium, canPick = true, canRetry = true),
            serverDetailModel(running, failed, listOf(tiny, medium), tiny, null),
        )
        assertFalse(serverDetailModel(running, failed, listOf(tiny), tiny, null).canRetry)
        val busy = failed.copy(active = ServerTurnSource.API, waiting = 1)
        assertFalse(serverDetailModel(running, busy, listOf(tiny, medium), tiny, null).canPick)
        assertFalse(serverDetailModel(running, busy, listOf(tiny, medium), tiny, null).canRetry)
    }

    @Test fun stopAndNoActiveModelDoNotShowTheLastKnownModelAsReady() {
        val ready = ServerRouteSnapshot(medium, null, 0)
        assertEquals(ServerDetailModelPhase.STOPPING, serverDetailModel(ServerState.Stopping, ready, listOf(tiny), tiny, null).phase)
        assertEquals(ServerDetailModelPhase.NO_ACTIVE, serverDetailModel(running, null, listOf(tiny), tiny, null).phase)
        assertEquals(ServerDetailModelPhase.CATALOG, serverDetailModel(ServerState.Idle, null, null, null, null).phase)
        assertEquals(ServerDetailModelPhase.EMPTY, serverDetailModel(ServerState.Idle, null, emptyList(), null, null).phase)
    }

    private val running = ServerState.Running("http://127.0.0.1:4040/v1", tiny.id, "unused", ServerAccess.PHONE)

    private fun modelFile(name: String) = ServerModel(
        file = DownloadedModelFile(
            modelId = "repo/Collection",
            fileName = name,
            status = FileDownloadStatus.DOWNLOADED,
            sizeBytes = 8_000,
            localPath = "/private",
            error = null,
            format = ModelFormat.GGUF
        ),
        path = "/private/$name"
    )

    @org.junit.Test fun releaseRejectsInternetEvenWithLocalNetworkPermission() {
        assertEquals(listOf(ServerAccess.PHONE, ServerAccess.WIFI), serverAccessModes())
        assertEquals(ServerAccess.PHONE, ServerAccess.INTERNET.releasedAccess())
        assertEquals(ServerAccess.INTERNET, ServerAccess.INTERNET.releasedAccess(internetEnabled = true))
        org.junit.Assert.assertFalse(allowedToShare(ServerAccess.INTERNET, 36, true))
        org.junit.Assert.assertFalse(allowedToShare(ServerAccess.INTERNET, 37, true))
    }
}
