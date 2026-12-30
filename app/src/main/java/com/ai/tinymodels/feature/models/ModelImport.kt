package com.ai.tinymodels.feature.models

import android.net.Uri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Bringing in a model file, the same from every screen: one file at a time, a name and progress for
 * the shared dialog, and a way to stop. [onResult] gets one sentence for the user, but not after a stop.
 */
internal class ModelImport(
    private val scope: CoroutineScope,
    private val importer: LocalModelImporter,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onResult: (String) -> Unit,
) {
    private val _progress = MutableStateFlow<ModelImportProgress?>(null)
    /** Null when nothing is being imported. */
    val progress = _progress.asStateFlow()
    private var job: Job? = null

    fun start(file: Uri) {
        if (!_progress.compareAndSet(null, ModelImportProgress(0L, -1L))) return
        job = scope.launch(dispatcher) {
            try {
                val name = importer.name(file)
                _progress.value = ModelImportProgress(0L, -1L, name)
                val result = importer(file) { copied, total -> _progress.value = ModelImportProgress(copied, total, name) }
                ensureActive()
                onResult(result)
            } finally {
                _progress.value = null
            }
        }
    }

    /** The part that was copied is deleted by the importer. */
    fun cancel() { job?.cancel() }
}
