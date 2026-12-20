package com.ai.tinymodels.feature.models

import androidx.annotation.StringRes
import com.ai.tinymodels.R
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.domain.usecase.model.ModelStorageGate
import java.io.File

internal class ModelRemovalUnavailable(@StringRes val reason: Int) : IllegalStateException()

/** The delete action must own both the transfer directory and runtime until Room is updated. */
internal suspend fun guardModelRemoval(
    engine: ModelManager,
    modelId: String,
    directory: File?,
    remove: suspend () -> Unit,
) {
    if (engine.isAppServerReserved) throw ModelRemovalUnavailable(R.string.model_mutation_stop_server)
    val noTransfer = ModelStorageGate.clean(directory) {
        if (!engine.withStorageAccess(modelId, remove)) {
            throw ModelRemovalUnavailable(
                if (engine.isAppServerReserved) R.string.model_mutation_stop_server else R.string.storage_model_busy
            )
        }
    }
    if (!noTransfer) throw ModelRemovalUnavailable(R.string.storage_download_active)
}
