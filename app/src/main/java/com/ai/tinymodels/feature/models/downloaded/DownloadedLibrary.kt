package com.ai.tinymodels.feature.models.downloaded

import com.ai.tinymodels.core.imagegen.ImageModel
import com.ai.tinymodels.core.imagegen.ImageSafetyWeights
import com.ai.tinymodels.data.addons.AddOn
import com.ai.tinymodels.data.addons.AddOnState
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import java.io.File
import kotlin.math.roundToInt

internal enum class LibraryKind { TEXT, IMAGE, ESSENTIAL }

internal enum class LibraryFilter(val kind: LibraryKind?) { ALL(null), TEXT(LibraryKind.TEXT), IMAGE(LibraryKind.IMAGE), ESSENTIAL(LibraryKind.ESSENTIAL) }

internal enum class LibrarySort { RECENT, NEWEST, NAME, LARGEST, SMALLEST, FASTEST }

/** How a model was used on this phone. A higher [speed] is faster: tokens per second, or pictures per second. */
internal data class ModelUse(val lastUsedAt: Long? = null, val count: Int = 0, val speed: Float? = null)

internal sealed interface LibraryModel {
    val key: String
    val name: String
    val bytes: Long
    val addedAt: Long
    val use: ModelUse
    fun matches(query: String): Boolean
}

/** MISSING: made for photos, but the file that reads them is not here. */
internal enum class PhotoReader { NONE, READY, MISSING }

internal enum class TextModelState { IDLE, IN_MEMORY, SERVING }

internal data class TextModel(
    val file: DownloadedModelFile,
    override val name: String,
    /** Null for a file from this phone. */
    val maker: String?,
    val parameters: String? = null,
    val quantization: String? = null,
    val context: String? = null,
    val photos: PhotoReader = PhotoReader.NONE,
    val thinking: Boolean = false,
    val photoReaderBytes: Long = 0,
    override val addedAt: Long = 0,
    override val use: ModelUse = ModelUse(),
    val state: TextModelState = TextModelState.IDLE,
) : LibraryModel {
    override val key get() = "text:${file.modelId}/${file.fileName}"
    override val bytes get() = file.sizeBytes + photoReaderBytes
    override fun matches(query: String) = listOf(name, file.modelId, file.fileName).any { it.contains(query, ignoreCase = true) }
}

internal data class PictureModel(
    val model: ImageModel,
    override val name: String,
    val maker: String?,
    /** The newest picture made with it. */
    val cover: File? = null,
    override val use: ModelUse = ModelUse(),
    val working: Boolean = false,
) : LibraryModel {
    override val key get() = "image:${model.id}"
    override val bytes get() = model.manifest.files.sumOf { it.sizeBytes }
    override val addedAt get() = model.addedAtMillis
    override fun matches(query: String) =
        (listOf(name, model.id, maker.orEmpty()) + model.manifest.files.map { it.name }).any { it.contains(query, ignoreCase = true) }
}

/** Small models that a feature needs. [addOn] is null for the picture check, which has its own download. */
internal enum class Essential(val addOn: AddOn?) {
    VOICES(AddOn.NATURAL_VOICES), SEARCH(AddOn.DOCUMENT_SEARCH), IMAGE_CHECK(null), CHESS(AddOn.CHESS);

    val bytes: Long get() = addOn?.bytes ?: ImageSafetyWeights.BYTES
}

internal data class EssentialModel(val which: Essential, val state: AddOnState) {
    val ready get() = state == AddOnState.Ready
}

internal data class LibraryStorage(val text: Long, val image: Long, val essential: Long, val unfinished: Long, val free: Long) {
    val used get() = text + image + essential + unfinished
    /** Too little for a typical next model, and there is something here to delete. */
    val almostFull get() = used > 0 && free < 2_000_000_000
}

internal enum class LibraryState { EMPTY, EMPTY_GROUP, NO_MATCH, LIST }

/** What one filter, sort and search leaves to show. */
internal data class LibraryView(
    val transfers: List<Transfer>,
    val texts: List<TextModel>,
    val pictures: List<PictureModel>,
    val essentials: List<EssentialModel>,
    val state: LibraryState,
)

/** Everything on this phone that is a model, whatever it is for. */
internal data class DownloadedLibrary(
    val texts: List<TextModel>,
    val pictures: List<PictureModel>,
    val essentials: List<EssentialModel>,
    val transfers: List<Transfer>,
    val freeBytes: Long,
) {
    private val ready = essentials.filter { it.ready }

    val storage = LibraryStorage(
        text = texts.sumOf { it.bytes }, image = pictures.sumOf { it.bytes }, essential = ready.sumOf { it.which.bytes },
        unfinished = transfers.sumOf { it.bytes }, free = freeBytes
    )

    fun count(filter: LibraryFilter): Int = when (filter) {
        LibraryFilter.ALL -> texts.size + pictures.size + ready.size
        LibraryFilter.TEXT -> texts.size
        LibraryFilter.IMAGE -> pictures.size
        LibraryFilter.ESSENTIAL -> ready.size
    }

    fun view(filter: LibraryFilter, sort: LibrarySort, query: String): LibraryView {
        val words = query.trim()
        fun shows(kind: LibraryKind) = filter.kind == null || filter.kind == kind
        val searching = words.isNotEmpty()
        val shownTexts = if (shows(LibraryKind.TEXT)) texts.filter { !searching || it.matches(words) }.sortedFor(sort) else emptyList()
        val shownPictures = if (shows(LibraryKind.IMAGE)) pictures.filter { !searching || it.matches(words) }.sortedFor(sort) else emptyList()
        // Those that are not here are offered only where people look for them.
        val shownEssentials = if (searching || !shows(LibraryKind.ESSENTIAL)) emptyList() else {
            val loading = transfers.mapTo(mutableSetOf()) { it.key }
            (if (filter == LibraryFilter.ESSENTIAL) essentials else ready).filterNot { it.transferKey in loading }
        }
        val shownTransfers = if (searching) emptyList() else transfers.filter { shows(it.kind) }
        val empty = shownTexts.isEmpty() && shownPictures.isEmpty() && shownEssentials.isEmpty() && shownTransfers.isEmpty()
        return LibraryView(shownTransfers, shownTexts, shownPictures, shownEssentials, when {
            !empty -> LibraryState.LIST
            count(LibraryFilter.ALL) == 0 && transfers.isEmpty() -> LibraryState.EMPTY
            searching -> LibraryState.NO_MATCH
            else -> LibraryState.EMPTY_GROUP
        })
    }
}

internal fun <T : LibraryModel> List<T>.sortedFor(sort: LibrarySort): List<T> = sortedWith(when (sort) {
    LibrarySort.RECENT -> compareByDescending<T> { it.use.lastUsedAt ?: 0L }.thenByDescending { it.addedAt }
    LibrarySort.NEWEST -> compareByDescending { it.addedAt }
    LibrarySort.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
    LibrarySort.LARGEST -> compareByDescending { it.bytes }
    LibrarySort.SMALLEST -> compareBy { it.bytes }
    LibrarySort.FASTEST -> compareByDescending<T> { it.use.speed ?: 0f }.thenByDescending { it.addedAt }
})

/** Every file to show, with the size of the photo reader that belongs to it. */
internal fun joinPhotoReaders(files: List<DownloadedModelFile>): List<Pair<DownloadedModelFile, Long>> {
    val (readers, models) = files.partition { it.fileName.isVisionProjectorFile() }
    val left = readers.groupBy { it.modelId }.toMutableMap()
    val rows = models.map { model -> model to left.remove(model.modelId).orEmpty().sumOf { it.sizeBytes } }
    return rows + left.values.flatten().filter { reader -> models.none { it.modelId == reader.modelId } }.map { it to 0L }
}

internal fun photoReader(canSee: Boolean, pipelineTag: String?, format: ModelFormat): PhotoReader = when {
    canSee -> PhotoReader.READY
    pipelineTag == "image-text-to-text" && format == ModelFormat.GGUF -> PhotoReader.MISSING
    else -> PhotoReader.NONE
}

private val compression = Regex(
    """(?i)[-_. ]*(?<![a-z0-9])(?:i?q[1-8](?:[_/](?:[0-9]+|k(?:[_/][sml])?|xx?[sl]|[xsn][sl]|[sml]))?|bf16|fp?(?:8|16|32)|int[248]|[248]-?bit)(?![a-z0-9])"""
)
private val container = Regex("""(?i)[-_. ]*(?<![a-z])(?:gguf|litert-?lm)(?![a-z])""")

/** "Qwen/Qwen3-1.7B-GGUF" as "Qwen3 1.7B": what people call it, without how it is packed. */
internal fun friendlyModelName(file: DownloadedModelFile): String {
    val basename = file.fileName.substringAfterLast('/').substringBeforeLast('.')
    if (file.fileName.isVisionProjectorFile()) return basename
    val source = if (file.isImported) basename else file.modelId.substringAfterLast('/')
    return source.replace(container, "").replace(compression, "").replace(Regex("[-_\\s]+"), " ").trim().ifBlank { basename }
}

/** Community models are named after their file; the tested ones already have a name. */
internal fun friendlyPictureName(name: String): String = if ('_' in name) name.replace(compression, "").replace('_', ' ').trim() else name

/** "517.69 MB" as "518 MB": from a hundred on, decimals only take room. */
internal fun shortSize(size: String): String {
    val number = size.substringBefore(' ').toDoubleOrNull() ?: return size
    return if (number < 100) size else number.roundToInt().toString() + " " + size.substringAfter(' ')
}

/** LIST: one column. GRID: two. SIDE: storage and filters stay beside a list. PANES: the details open beside it. */
internal enum class LibraryLayout { LIST, GRID, SIDE, PANES }

internal fun libraryLayout(widthDp: Float, heightDp: Float): LibraryLayout = when {
    widthDp >= 560 && heightDp < 440 -> LibraryLayout.SIDE
    widthDp >= 900 -> LibraryLayout.PANES
    widthDp >= 600 -> LibraryLayout.GRID
    else -> LibraryLayout.LIST
}

/** The last card of a group has no neighbour when the number is odd; then it leaves no gap. */
internal fun takesWholeRow(index: Int, size: Int, columns: Int): Boolean = columns > 1 && index == size - 1 && index % columns == 0
