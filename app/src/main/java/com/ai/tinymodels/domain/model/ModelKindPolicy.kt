package com.ai.tinymodels.domain.model

import com.ai.tinymodels.core.imagegen.DiffusionGgufProbe
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import java.net.URI
import java.util.Locale

/** Classifies files, not entire repositories. A .gguf extension is only a container hint. */
internal object ModelKindPolicy {
    sealed interface Kind {
        data object Chat : Kind
        data class Image(val catalogId: String?) : Kind
        data object Unverified : Kind
        data object UnsupportedFormat : Kind
    }

    private val imagePipelines = setOf("text-to-image", "image-to-image")
    private val imageTags = imagePipelines + setOf("diffusers", "stable-diffusion", "sd-turbo", "lcm")
    private val textPipelines = setOf(
        "text-generation", "text2text-generation", "image-text-to-text", "any-to-any",
        "conversational", "text-to-text",
    )

    private data class PinnedFile(val repo: String, val revision: String, val file: String, val catalogId: String)

    private val imageFiles by lazy {
        ImageModelCatalog.entries.flatMap { manifest ->
            manifest.files.mapNotNull { file ->
                val uri = URI(file.downloadUrl ?: return@mapNotNull null)
                if (uri.scheme != "https" || !uri.host.equals("huggingface.co", ignoreCase = true)) {
                    return@mapNotNull null
                }
                val pieces = uri.path.trimStart('/').split('/', limit = 5)
                if (pieces.size != 5 || pieces[2] != "resolve") return@mapNotNull null
                PinnedFile("${pieces[0]}/${pieces[1]}", pieces[3], pieces[4], manifest.id)
            }
        }
    }

    /** Chat may still display a mixed repo's self-contained LiteRT containers. */
    fun isImageCandidate(summary: ModelSummary): Boolean {
        if (summary.siblings.any { it.endsWith(".litertlm", ignoreCase = true) }) return false
        return imageFiles.any { it.repo.equals(summary.modelId, ignoreCase = true) } ||
            hasImageMetadata(summary.pipelineTag, summary.libraryName, summary.tags)
    }

    fun kindOf(details: ModelDetails, fileName: String): Kind {
        if (fileName !in details.siblings) return Kind.Unverified
        if (fileName.endsWith(".litertlm", ignoreCase = true)) return Kind.Chat
        if (!fileName.endsWith(".gguf", ignoreCase = true) || fileName.isVisionProjectorFile()) {
            return Kind.UnsupportedFormat
        }

        val pinned = imageFiles.firstOrNull {
            it.repo.equals(details.id, ignoreCase = true) && it.file == fileName
        }
        if (pinned != null) {
            return Kind.Image(pinned.catalogId.takeIf { pinned.revision == details.sha })
        }
        val imageRepo = imageFiles.any { it.repo.equals(details.id, ignoreCase = true) }
        val architecture = DiffusionGgufProbe.architectureKind(details.ggufArchitecture)
        if (imageRepo || architecture == DiffusionGgufProbe.Kind.DIFFUSION_GGUF ||
            hasImageMetadata(details.pipelineTag, details.libraryName, details.tags)
        ) return Kind.Image(null)

        return if (architecture == DiffusionGgufProbe.Kind.CHAT_GGUF ||
            details.pipelineTag.normalized() in textPipelines ||
            details.tags.any { it.normalized() in textPipelines }
        ) Kind.Chat else Kind.Unverified
    }

    fun isChatFile(details: ModelDetails, fileName: String): Boolean = kindOf(details, fileName) == Kind.Chat

    fun mayDownloadForChat(details: ModelDetails, fileName: String): Boolean =
        isChatFile(details, fileName) || (
            fileName in details.mmprojFiles &&
                details.allRunnableFiles.any { fileName in details.companionFilesFor(it) }
            )

    private fun hasImageMetadata(pipeline: String?, library: String?, tags: List<String>): Boolean =
        pipeline.normalized() in imagePipelines || library.normalized() == "diffusers" ||
            tags.any { tag -> tag.normalized().removePrefix("library:").removePrefix("pipeline_tag:") in imageTags }

    private fun String?.normalized() = orEmpty().trim().lowercase(Locale.ROOT)
}
