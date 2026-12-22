package com.ai.tinymodels.domain.model

import com.ai.tinymodels.core.common.TinyConstants

/** A browsable model from the HuggingFace catalog. */
data class ModelSummary(
    val id: String,
    val modelId: String,
    val author: String,
    val likes: Int?,
    val downloads: Long?,
    val tags: List<String>,
    val libraryName: String?,
    val pipelineTag: String?,
    val lastModified: String?,
    val siblings: List<String> = emptyList(),
    val createdAt: String? = null,
    val trendingScore: Double? = null,
    val license: String? = null,
    /**
     * Max context length (tokens) from Hub GGUF metadata, when the API
     * returned it for this entry. The list endpoint only carries it when
     * `gguf` is expanded, so it is frequently null — never assume it.
     */
    val contextLength: Int? = null
) {
    /** True if any sibling file is a runnable runtime format. */
    val hasRuntimeFiles: Boolean
        get() = siblings.any { it.isRuntimeFile() }

    /** Count of runnable model files in siblings (vision projectors excluded). */
    val runtimeFileCount: Int
        get() = siblings.count { it.isRuntimeFile() }

    /** True when any sibling file is of [format] (e.g. a `.gguf` inside the repo). */
    fun hasFormat(format: ModelFormat): Boolean =
        siblings.any { it.endsWith(format.extension, ignoreCase = true) }

    private fun String.isRuntimeFile() = isRunnableFile() && !isVisionProjectorFile()
}

/**
 * True when the file is a vision projector (`mmproj`), i.e. the companion
 * weights a multimodal GGUF model uses to read images.
 *
 * Projectors share the `.gguf` extension but are NOT language models: loading
 * one as a model fails inside llama.cpp. They must be downloaded and kept in
 * the same folder as their main model, never offered as a standalone model.
 */
fun String.isVisionProjectorFile(): Boolean =
    endsWith(".gguf", ignoreCase = true) &&
        (contains("mmproj", ignoreCase = true) || contains("projector", ignoreCase = true))

/** One page of catalog results. */
data class CatalogPage(
    val models: List<ModelSummary>,
    /** True when the hub may hold more matches beyond this page. */
    val hasMore: Boolean
)

/**
 * Raw models fetched per browse branch for the first catalog page.
 * "Load more" grows this window in [CATALOG_PAGE_SIZE] steps.
 */
const val CATALOG_PAGE_SIZE = 60

/** Extensions of every model file the app can download and track. */
internal val MODEL_FILE_EXTENSIONS = listOf(".litertlm", ".gguf")

/**
 * Display name for a model file: strips the directory path and a supported
 * model-file extension (e.g. "model_G5.litertlm" -> "model_G5").
 */
fun String.modelFileDisplayName(): String {
    val base = substringAfterLast('/')
    return MODEL_FILE_EXTENSIONS.firstOrNull { base.endsWith(it, ignoreCase = true) }
        ?.let { base.dropLast(it.length) }
        ?: base
}

/** Supported model file formats, each with the extension it ships as. */
enum class ModelFormat(val extension: String) {
    LITERTLM(".litertlm"),
    TASK(".task"),
    TFLITE(".tflite"),
    GGUF(".gguf");

    /** Short user-facing label for this format (shown on model/file rows). */
    val displayName: String
        get() = when (this) {
            LITERTLM -> "LiteRT-LM"
            TASK -> "MediaPipe"
            TFLITE -> "TFLite"
            GGUF -> "GGUF"
        }

    companion object {
        /** Best-effort format detection from a file name. Defaults to LiteRT-LM. */
        fun fromFileName(fileName: String): ModelFormat = when {
            fileName.endsWith(".task", ignoreCase = true) -> TASK
            fileName.endsWith(".tflite", ignoreCase = true) -> TFLITE
            fileName.endsWith(".gguf", ignoreCase = true) -> GGUF
            else -> LITERTLM
        }
    }
}

/** Full details for a single model, including downloadable files. */
data class ModelDetails(
    val id: String,
    val author: String?,
    val pipelineTag: String?,
    val libraryName: String?,
    val tags: List<String>,
    val downloads: Long?,
    val likes: Int?,
    val lastModified: String?,
    val createdAt: String?,
    val siblings: List<String>,
    /** Total repo size in bytes (HF `usedStorage`) — shown as the download size. */
    val usedStorage: Long?,
    val sha: String?,
    /** HF gating ("auto"/"manual"/false). Non-null & not "false" means access is gated. */
    val gated: String?,
    val disabled: Boolean,
    /** Sample prompts from the model card (HF `widgetData[].text`). */
    val widgetPrompts: List<String>,
    /** Upstream base model (from cardData.base_model). */
    val baseModel: String?,
    val license: String? = null,
    val trendingScore: Double? = null,
    /** Best-effort parameter count from safetensors/gguf metadata. */
    val parameterCount: Long? = null,
    /** Best-effort max context length from gguf/config metadata. */
    val contextLength: Int? = null,
    /** Total bytes of GGUF weights reported by Hub metadata, when available. */
    val ggufTotalBytes: Long? = null,
    /** GGUF architecture (e.g. llama, gemma), when available. */
    val ggufArchitecture: String? = null
) {
    /** Files that can be run by the LiteRT-LM runtime. */
    val liteRtFiles: List<String>
        get() = siblings.filter { it.endsWith(TinyConstants.MODEL_FILE_EXTENSION, ignoreCase = true) }

    /** MediaPipe .task files (single-file bundles with tokenizer + chat template). */
    val taskFiles: List<String>
        get() = siblings.filter { it.endsWith(".task", ignoreCase = true) }

    /** TensorFlow Lite .tflite files (requires external tokenizer). */
    val tfliteFiles: List<String>
        get() = siblings.filter { it.endsWith(".tflite", ignoreCase = true) }

    /** GGUF model files for the llama.cpp runtime (vision projectors excluded). */
    val ggufFiles: List<String>
        get() = siblings.filter {
            it.endsWith(".gguf", ignoreCase = true) && !it.isVisionProjectorFile()
        }

    /** Companion vision projectors (`mmproj`) shipped alongside the models. */
    val mmprojFiles: List<String>
        get() = siblings.filter { it.isVisionProjectorFile() }

    /** True when the repo ships a companion mmproj (vision projector) file. */
    val hasVisionSupport: Boolean
        get() = mmprojFiles.isNotEmpty()

    /** Only .litertlm files - the only format supported by LiteRT-LM runtime. */
    val runtimeFiles: List<String>
        get() = siblings.filter { it.endsWith(TinyConstants.MODEL_FILE_EXTENSION, ignoreCase = true) }

    /** All files with a verified chat download route (companion files are excluded). */
    val allRunnableFiles: List<String>
        get() = siblings.filter { ModelKindPolicy.isChatFile(this, it) }

    /**
     * Every model container in the repo, including formats this build cannot
     * run yet (`.task`, `.tflite`). The details screen lists them so the user
     * sees what the repo contains, and the download guard explains why they
     * cannot be used.
     */
    val allModelFiles: List<String>
        get() = siblings.filter {
            !it.isVisionProjectorFile() &&
                (ModelFilePolicy.isRunnable(it) || ModelFilePolicy.isKnownUnsupported(it))
        }

    /**
     * Companion files that must be downloaded together with [fileName].
     *
     * A GGUF model with an `mmproj` sibling needs the projector on disk for
     * vision to work, so it is fetched automatically instead of being offered
     * as a separate download. Projectors themselves have no companions.
     */
    fun companionFilesFor(fileName: String): List<String> {
        if (!fileName.endsWith(".gguf", ignoreCase = true) || fileName.isVisionProjectorFile()) {
            return emptyList()
        }
        val projectors = mmprojFiles
        if (projectors.isEmpty()) return emptyList()
        // Prefer the projector closest by name — a repo can ship several models.
        return listOfNotNull(projectors.maxByOrNull { commonPrefixLength(fileName, it) })
    }

    /** True when access requires accepting a license / login on HuggingFace. */
    val isGated: Boolean
        get() = gated != null && gated != "false" && gated.isNotBlank()
}

private fun String.isRunnableFile() =
    MODEL_FILE_EXTENSIONS.any { endsWith(it, ignoreCase = true) }

/** Length of the case-insensitive common prefix of [a] and [b]. */
private fun commonPrefixLength(a: String, b: String): Int {
    val limit = minOf(a.length, b.length)
    var i = 0
    while (i < limit && a[i].equals(b[i], ignoreCase = true)) i++
    return i
}

/** A model that has been downloaded onto the device (lightweight parent metadata). */
data class DownloadedModel(
    val modelId: String,
    val author: String?,
    val libraryName: String?,
    val pipelineTag: String?,
    val localPath: String,
    val downloadedAt: Long
)

/** Per-file download lifecycle status. */
enum class FileDownloadStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    /** Stopped by the user; the partial file is kept so Resume continues it. */
    PAUSED,
    DOWNLOADED,
    FAILED
}

/** A single downloadable file tracked under its parent [DownloadedModel]. */
data class DownloadedModelFile(
    val modelId: String,
    val fileName: String,
    val status: FileDownloadStatus,
    val sizeBytes: Long,
    val localPath: String?,
    val error: String?,
    /** True when this file was imported from external storage (any supported format). */
    val isImported: Boolean = false,
    /** The format of this model file. */
    val format: ModelFormat = ModelFormat.LITERTLM
)

/** Metadata about the currently loaded model + how it was loaded. */
data class LoadedModel(
    val modelId: String,
    val backendUsed: BackendPreference,
    val maxNumTokens: Int,
    /** True when the live engine exposes a vision encoder (photo input works). */
    val visionEnabled: Boolean = false
)