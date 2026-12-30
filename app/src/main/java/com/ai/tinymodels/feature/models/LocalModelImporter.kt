package com.ai.tinymodels.feature.models

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import com.ai.tinymodels.data.imagegen.ImageModelTransferException
import com.ai.tinymodels.data.imagegen.ImageModelTransferIssue
import com.ai.tinymodels.domain.repository.ModelRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** All local file pickers use the same routing. A refused image must never reach the chat importer. */
class LocalModelImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val imageModels: ImageModelRepository,
    private val chatModels: ModelRepository,
) {
    /** What the file is called where it was picked. */
    fun name(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { row ->
            if (row.moveToFirst()) row.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    suspend operator fun invoke(
        uri: Uri,
        onProgress: (Long, Long) -> Unit
    ): String {
        val image = try {
            imageModels.importIfRecognized(uri, BuildConfig.IMAGE_STUDIO_PREVIEW) { copied, total ->
                onProgress(copied, total)
            }
        } catch (failure: ImageModelTransferException) {
            return context.getString(when (failure.reason) {
                ImageModelTransferIssue.LOW_STORAGE -> R.string.image_studio_disk_fit
                ImageModelTransferIssue.LOW_RAM -> R.string.image_studio_no_fit
                ImageModelTransferIssue.BUSY -> R.string.image_studio_busy
                ImageModelTransferIssue.INVALID_FILE -> R.string.image_studio_download_invalid
                ImageModelTransferIssue.UNAVAILABLE -> if (BuildConfig.IMAGE_STUDIO_PREVIEW) {
                    R.string.image_model_import_unsupported
                } else R.string.image_studio_unavailable
                else -> R.string.model_import_open_failed
            })
        }
        if (image != null) {
            return context.getString(R.string.settings_model_imported, context.getString(image.manifest.displayNameRes))
        }
        return when (val result = chatModels.importModel(uri, onProgress)) {
            is AppResult.Success -> context.getString(R.string.settings_model_imported, result.data.modelId)
            is AppResult.Error -> context.getString(R.string.settings_import_failed, result.error.message.orEmpty())
        }
    }
}
