package com.ai.tinymodels.core.imagegen

import com.ai.tinymodels.domain.model.ImageModelFamily
import java.io.File
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.security.MessageDigest

enum class ImageFileRole { CHECKPOINT, VAE, TAE, CLIP }

data class ImageModelFile(
    val name: String,
    val sizeBytes: Long,
    val sha256: String,
    val role: ImageFileRole,
    val downloadUrl: String? = null,
)

data class ImageModelManifest(
    val id: String,
    val displayNameRes: Int,
    val family: ImageModelFamily,
    val license: String,
    val files: List<ImageModelFile>,
    val defaultWidth: Int,
    val defaultHeight: Int,
    val minSteps: Int,
    val maxSteps: Int,
    val defaultSteps: Int,
    val defaultGuidance: Float,
    val requiresGuidanceOne: Boolean,
    val minRamMb: Int,
    /** Optional square output tiers, enabled only after measuring that model. */
    val highResolutionRamMb: Map<Int, Int> = emptyMap(),
    /** The one sampler validated for this checkpoint. */
    val defaultSampler: String = "euler_a",
    val displayName: String? = null,
)

private val modelId = Regex("[a-z0-9][a-z0-9_-]{0,95}")
private val filename = Regex("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,127}\\.(gguf|safetensors)")
private val digest = Regex("[a-fA-F0-9]{64}")
private const val MAX_WEIGHT_BYTES = 32L * 1024 * 1024 * 1024
// Native writes a temporary PNG and the gallery stages a second copy. Reserve
// space for both (including metadata) without charging already-installed weights.
internal const val IMAGE_GENERATION_WORKSPACE_BYTES = 32L * 1024 * 1024
private const val STORAGE_MARGIN_BYTES = 500L * 1024 * 1024

fun ImageModelManifest.validate(): Result<Unit> = try {
    require((modelId.matches(id) || id.matches(Regex("hub:[a-f0-9]{64}"))) && displayNameRes > 0)
    require(license.isNotBlank() && license.length <= 2048)
    require(defaultWidth in 64..512 && defaultWidth % 64 == 0)
    require(defaultHeight in 64..512 && defaultHeight % 64 == 0)
    require(minSteps in 1..100 && maxSteps in minSteps..100 && defaultSteps in minSteps..maxSteps)
    require(defaultGuidance in 1f..20f)
    if (requiresGuidanceOne) require(defaultGuidance == 1f)
    when (family) {
        ImageModelFamily.SD15_LCM -> {
            require(defaultSampler == "lcm" && requiresGuidanceOne)
            require(minSteps in 4..8 && maxSteps in minSteps..8)
            require(defaultWidth == 512 && defaultHeight == 512 && highResolutionRamMb.isEmpty())
        }
        else -> {
            require(defaultSampler == "euler_a")
            require(family != ImageModelFamily.SDXS || requiresGuidanceOne)
            if (requiresGuidanceOne) require(minSteps == 1 && maxSteps == 1)
        }
    }
    require(minRamMb > 0)
    require(highResolutionRamMb.all { (edge, ram) -> (edge == 768 || edge == 1024) && ram >= minRamMb })
    require(files.size in 1..ImageFileRole.entries.size)
    require(files.any { it.role == ImageFileRole.CHECKPOINT })
    require(files.distinctBy { it.role }.size == files.size)
    require(files.distinctBy { it.name.lowercase() }.size == files.size)
    for (file in files) {
        require(filename.matches(file.name) && ".." !in file.name)
        require(file.sizeBytes in 1..MAX_WEIGHT_BYTES && digest.matches(file.sha256))
        file.downloadUrl?.let {
            val uri = URI.create(it)
            require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null)
            require(uri.fragment == null && !uri.path.isNullOrBlank())
        }
    }
    Result.success(Unit)
} catch (invalid: IllegalArgumentException) {
    Result.failure(invalid)
}

/** Reserve space only when transferring model weights. */
fun ImageModelManifest.requiredFreeBytes(): Long {
    validate().getOrThrow()
    return files.sumOf { it.sizeBytes } + STORAGE_MARGIN_BYTES
}

/** Blocking I/O. Only pass a package directory under the app's private model root. */
internal fun ImageModelManifest.verifyFiles(
    dir: File,
    checkCancelled: () -> Unit = {},
): Result<Unit> = try {
    validate().getOrThrow()
    require(Files.isDirectory(dir.toPath(), NOFOLLOW_LINKS))
    val sha = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(128 * 1024)
    for (file in files) {
        val path = dir.toPath().resolve(file.name)
        require(Files.isRegularFile(path, NOFOLLOW_LINKS) && Files.size(path) == file.sizeBytes)
        Files.newInputStream(path, NOFOLLOW_LINKS).use { input ->
            while (true) {
                checkCancelled()
                val bytes = input.read(buffer)
                if (bytes < 0) break
                sha.update(buffer, 0, bytes)
            }
        }
        require(sha.digest().toHexString().equals(file.sha256, ignoreCase = true))
    }
    Result.success(Unit)
} catch (invalid: IllegalArgumentException) {
    Result.failure(invalid)
} catch (io: IOException) {
    Result.failure(io)
}
