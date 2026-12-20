package com.ai.tinymodels.feature.server

import com.ai.tinymodels.core.inference.gguf.GgufMetadataReader
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.domain.model.modelFileDisplayName
import java.io.File
import java.util.Locale

// Preserve a real quantization suffix while turning ordinary filename/slug separators into spaces.
private val quantizationToken = Regex(
    """(?i)(?<![a-z0-9])(?:i?q[1-8](?:_[0-9]+|_k(?:_[sml])?|_xx[sl]|_[xsn][sl]|_[sml])?|bf16|fp(?:8|16|32)|f(?:16|32)|(?:nv|mx)fp4|int[248]|[248][-_ ]?bit)(?![a-z0-9])"""
)

internal fun serverQuantization(fileName: String): String? =
    quantizationToken.find(fileName.modelFileDisplayName())?.value?.uppercase(Locale.ROOT)?.let {
        when (it) {
            "F16" -> "FP16"
            "F32" -> "FP32"
            else -> it
        }
    }

internal fun serverDisplayName(file: DownloadedModelFile, embeddedTitle: String?): String {
    val basename = file.fileName.modelFileDisplayName()
    if (!file.isImported) {
        embeddedTitle?.replace(Regex("[\\p{Cc}\\s]+"), " ")?.trim()?.take(160)
            ?.takeUnless { it.isBlank() }?.let { return it }
    }
    val slug = if (file.isImported) basename else file.modelId.substringAfterLast('/')
    return buildString {
        val separators = if (file.isImported) Regex("_+") else Regex("[_-]+")
        var start = 0
        for (quant in quantizationToken.findAll(slug)) {
            append(slug.substring(start, quant.range.first).replace(separators, " "))
            append(quant.value)
            start = quant.range.last + 1
        }
        append(slug.substring(start).replace(separators, " "))
    }.trim().ifBlank { basename.ifBlank { file.fileName.substringAfterLast('/') } }
}

/** Read local GGUF header metadata, not tensors. Never needed for API catalog enumeration. */
internal fun ServerModel.withDownloadedMetadata(): ServerModel {
    if (ModelFormat.fromFileName(file.fileName) != ModelFormat.GGUF) return this
    val metadata = runCatching { GgufMetadataReader.read(File(path)) }.getOrNull() ?: return this
    return copy(
        embeddedTitle = metadata.name.takeUnless { file.isImported },
        quantization = quantization ?: metadata.fileType?.let(ggufQuantizations::get),
    )
}

private val ggufQuantizations = mapOf(
    0 to "FP32", 1 to "FP16", 2 to "Q4_0", 3 to "Q4_1", 7 to "Q8_0", 8 to "Q5_0", 9 to "Q5_1",
    10 to "Q2_K", 11 to "Q3_K_S", 12 to "Q3_K_M", 13 to "Q3_K_L", 14 to "Q4_K_S", 15 to "Q4_K_M",
    16 to "Q5_K_S", 17 to "Q5_K_M", 18 to "Q6_K",
)
