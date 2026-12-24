package com.ai.tinymodels.core.database.entities

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.ai.tinymodels.R
import com.ai.tinymodels.core.imagegen.ImageFileRole
import com.ai.tinymodels.core.imagegen.ImageModelFile
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.imagegen.validate
import com.ai.tinymodels.domain.model.ImageModelFamily
import java.security.MessageDigest

@Entity(tableName = "hub_image_manifests")
data class HubImageManifestEntity(
    @PrimaryKey val id: String,
    val repoId: String,
    val revision: String,
    val file: String,
    val sha256: String,
    val size: Long,
    val family: String,
    val minSteps: Int,
    val maxSteps: Int,
    val defaultSteps: Int,
    val defaultGuidance: Float,
    val requiresGuidanceOne: Boolean,
    val sampler: String,
    val minRamMb: Int,
    val licenseTag: String,
    val licenseText: String,
    val licenseHash: String,
    val addedAt: Long,
) {
    val acceptanceId get() = "$repoId@$revision#$licenseHash"

    internal fun verifiedManifest(): ImageModelManifest {
        require(repoId.matches(Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,95}/[A-Za-z0-9][A-Za-z0-9_.-]{0,95}")) && ".." !in repoId)
        require(revision.matches(Regex("[a-f0-9]{40}")) && sha256.matches(Regex("[a-f0-9]{64}")))
        require(id == idFor(repoId, revision, file, sha256) && file.endsWith(".gguf"))
        require(size in 300_000_000L..2_600_000_000L)
        require(licenseTag in setOf("creativeml-openrail-m", "openrail", "openrail++", "apache-2.0", "mit", "cc-by-4.0"))
        val licenseBytes = licenseText.toByteArray(Charsets.UTF_8)
        require(licenseText.isNotBlank() && licenseBytes.size <= 256 * 1024 && sha(licenseBytes) == licenseHash)
        val manifest = ImageModelManifest(
            id, R.string.model_details_title, ImageModelFamily.valueOf(family), licenseTag,
            listOf(ImageModelFile(file, size, sha256, ImageFileRole.CHECKPOINT,
                "https://huggingface.co/$repoId/resolve/$revision/$file")),
            512, 512, minSteps, maxSteps, defaultSteps, defaultGuidance, requiresGuidanceOne, minRamMb,
            defaultSampler = sampler, displayName = file.removeSuffix(".gguf"),
        )
        manifest.validate().getOrThrow()
        return manifest
    }

    companion object {
        fun idFor(repoId: String, revision: String, file: String, sha256: String): String =
            "hub:" + sha(listOf(repoId, revision, file, sha256).joinToString("\u0000").toByteArray(Charsets.UTF_8))

        private fun sha(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
