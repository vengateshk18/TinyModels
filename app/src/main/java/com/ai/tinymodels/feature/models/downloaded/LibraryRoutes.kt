package com.ai.tinymodels.feature.models.downloaded

import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.core.os.bundleOf
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.DEFAULT_ARGS_KEY
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavBackStackEntry
import com.ai.tinymodels.feature.imagegen.DownloadedImageModelDetailScreen
import com.ai.tinymodels.feature.models.DownloadedFileDetailViewModel
import com.ai.tinymodels.feature.models.screens.DownloadedFileDetailScreen

/** The places outside the list. The same for the Models tab and the page opened from Settings and Home. */
internal class LibraryRoutes(
    val text: (modelId: String, fileName: String) -> Unit,
    val picture: (id: String) -> Unit,
    val essential: (Essential) -> Unit,
    val modelPage: (modelId: String) -> Unit,
    val chat: (modelId: String) -> Unit,
    val serve: (path: String) -> Unit,
    val generate: (id: String) -> Unit,
    /** The feature that needs a helper model. */
    val feature: (Essential) -> Unit,
)

internal sealed interface LibrarySelection {
    data class Text(val modelId: String, val fileName: String) : LibrarySelection
    data class Picture(val id: String) : LibrarySelection
    data class Helper(val which: Essential) : LibrarySelection
}

internal fun DownloadedLibrary.selection(key: String?): LibrarySelection? =
    texts.firstOrNull { it.key == key }?.let { LibrarySelection.Text(it.file.modelId, it.file.fileName) }
        ?: pictures.firstOrNull { it.key == key }?.let { LibrarySelection.Picture(it.model.id) }
        ?: essentials.firstOrNull { it.transferKey == key }?.let { LibrarySelection.Helper(it.which) }

/** The same model pages, beside the list instead of on top of it. */
@Composable
internal fun LibraryPane(selection: LibrarySelection, routes: LibraryRoutes, onClose: () -> Unit) = when (selection) {
    is LibrarySelection.Text -> DownloadedFileDetailScreen(
        onBack = null, onDeleted = onClose, onStartChat = routes.chat, onServeModel = routes.serve, viewModel = fileViewModel(selection)
    )
    is LibrarySelection.Picture -> DownloadedImageModelDetailScreen(selection.id, onBack = null, onDeleted = onClose, onGenerate = routes.generate)
    is LibrarySelection.Helper -> EssentialDetailScreen(selection.which, null, routes.feature)
}

/** The page reads its model from the route. Beside the list there is no route, so the same arguments are handed over here. */
@Composable
private fun fileViewModel(file: LibrarySelection.Text): DownloadedFileDetailViewModel {
    val entry = LocalViewModelStoreOwner.current as NavBackStackEntry
    val owner = remember(entry, file) { WithArguments(entry, bundleOf("modelId" to file.modelId, "fileName" to file.fileName)) }
    return hiltViewModel(owner, "beside:${file.modelId}/${file.fileName}")
}

private class WithArguments(entry: NavBackStackEntry, arguments: Bundle) : ViewModelStoreOwner by entry, HasDefaultViewModelProviderFactory {
    override val defaultViewModelProviderFactory = entry.defaultViewModelProviderFactory
    override val defaultViewModelCreationExtras: CreationExtras =
        MutableCreationExtras(entry.defaultViewModelCreationExtras).apply { this[DEFAULT_ARGS_KEY] = arguments }
}
