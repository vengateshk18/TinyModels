package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.domain.model.isVisionProjectorFile
import java.io.File

/** The mmproj file next to [modelFile] that lets it read photos. With several, the closest name wins. */
internal fun findVisionProjector(modelFile: File): File? {
    val name = modelFile.nameWithoutExtension
    return modelFile.parentFile?.listFiles()
        ?.filter { it.isFile && it.absolutePath != modelFile.absolutePath && it.name.isVisionProjectorFile() }
        ?.maxByOrNull { it.nameWithoutExtension.commonPrefixWith(name, ignoreCase = true).length }
}
