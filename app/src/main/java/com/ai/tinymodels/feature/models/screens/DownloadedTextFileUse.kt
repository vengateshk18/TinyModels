package com.ai.tinymodels.feature.models.screens

import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.ModelFilePolicy
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import java.io.File

/** Chat accepts a repository preference. Serving, unlike chat, needs an exact local path. */
internal data class DownloadedTextFileUse(val kind: Kind, val servePath: String?) {
    enum class Kind { CHAT, PROJECTOR, UNSUPPORTED }

    companion object {
        fun forFile(file: DownloadedModelFile): DownloadedTextFileUse {
            val kind = when {
                file.fileName.isVisionProjectorFile() -> Kind.PROJECTOR
                ModelFilePolicy.isRunnable(file.fileName) -> Kind.CHAT
                else -> Kind.UNSUPPORTED
            }
            val path = file.localPath?.takeIf { kind == Kind.CHAT && it.isNotBlank() }?.let { directory ->
                File(directory, file.fileName.substringAfterLast('/')).absolutePath
            }
            return DownloadedTextFileUse(kind, path)
        }
    }
}
