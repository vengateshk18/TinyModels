package com.ai.tinymodels.feature.imagegen

import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class ImageContentReportsTest {
    private val id = UUID.fromString("abee15aa-00a6-4334-b3b3-af01039ed719")
    private val timestampMarker = Any()

    @Test fun reportAndThrottleUseTheSameReportIdAndServerTimestamp() {
        val (report, throttle) = ImageContentReport(id, ImageReportCategory.OTHER, "sdxs-q8", "1.2.0")
            .firestoreWrites("anonymous-account-123", timestampMarker)
        assertEquals("imageReports", report.collection)
        assertEquals(id.toString(), report.documentId)
        assertEquals(mapOf(
            "category" to "other", "model" to "sdxs-q8",
            "appVersion" to "1.2.0", "receivedAt" to timestampMarker,
        ), report.fields)
        assertEquals("reportThrottle", throttle.collection)
        assertEquals("anonymous-account-123", throttle.documentId)
        assertEquals(mapOf("lastReportId" to id.toString(), "receivedAt" to timestampMarker), throttle.fields)
        assertFalse(report.fields.values.contains(throttle.documentId))
    }

    @Test fun unexpectedLocalPathsAndFreeformLabelsAreNotSubmitted() {
        val report = ImageContentReport(id, ImageReportCategory.HARMFUL, "/private/model.gguf", "version label")
            .firestoreWrites("anonymous", timestampMarker).first()
        assertEquals("harmful", report.fields["category"])
        assertEquals("unknown", report.fields["model"])
        assertEquals("unknown", report.fields["appVersion"])
    }

    @Test fun throttleDocumentKeyRejectsPaths() {
        val incident = ImageContentReport(id, ImageReportCategory.VIOLENT, "model", "1")
        assertThrows(IllegalArgumentException::class.java) {
            incident.firestoreWrites("../private", timestampMarker)
        }
    }
}
