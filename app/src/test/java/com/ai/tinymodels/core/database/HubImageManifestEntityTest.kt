package com.ai.tinymodels.core.database

import com.ai.tinymodels.core.database.entities.HubImageManifestEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class HubImageManifestEntityTest {
    private val repo = "publisher/model"
    private val revision = "1".repeat(40)
    private val weights = "2".repeat(64)
    private val file = "weights.gguf"
    private val terms = "Sample license terms."
    private val hash = MessageDigest.getInstance("SHA-256").digest(terms.toByteArray())
        .joinToString("") { "%02x".format(it) }
    private val row = HubImageManifestEntity(HubImageManifestEntity.idFor(repo, revision, file, weights),
        repo, revision, file, weights, 600_000_000, "SD15_LCM", 4, 8, 6, 1f, true,
        "lcm", 7168, "openrail", terms, hash, 0)

    @Test fun sameFileNameAcrossHubRevisionsNeverSharesStorageOrConsent() {
        val nextRevision = "4".repeat(40)
        val nextId = HubImageManifestEntity.idFor(repo, nextRevision, file, weights)
        val next = row.copy(revision = nextRevision, id = nextId)
        assertTrue(row.id != next.verifiedManifest().id)
        assertTrue(row.acceptanceId != next.acceptanceId)
        assertTrue(runCatching { row.copy(revision = nextRevision).verifiedManifest() }.isFailure)
    }

    @Test fun validatesImmutableWeightAndTerms() {
        assertEquals("https://huggingface.co/$repo/resolve/$revision/$file", row.verifiedManifest().files.single().downloadUrl)
        assertEquals("$repo@$revision#$hash", row.acceptanceId)
        assertTrue(runCatching { row.copy(licenseText = "Changed").verifiedManifest() }.isFailure)
        assertTrue(runCatching { row.copy(sha256 = "3".repeat(64)).verifiedManifest() }.isFailure)
        assertTrue(runCatching { row.copy(file = "../unsafe.gguf").verifiedManifest() }.isFailure)
    }
}
