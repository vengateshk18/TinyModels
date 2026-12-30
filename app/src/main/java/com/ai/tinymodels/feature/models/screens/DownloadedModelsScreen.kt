package com.ai.tinymodels.feature.models.screens

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.models.DownloadedModelsViewModel
import com.ai.tinymodels.feature.models.downloaded.DownloadedLibraryContent
import com.ai.tinymodels.feature.models.downloaded.LibraryActions
import com.ai.tinymodels.feature.models.downloaded.LibraryPane
import com.ai.tinymodels.feature.models.downloaded.LibraryRoutes

/** The Downloaded list as a page of its own, opened from Home and Settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DownloadedModelsScreen(
    onBack: () -> Unit, routes: LibraryRoutes, onBrowse: () -> Unit, onBrowsePictures: () -> Unit, viewModel: DownloadedModelsViewModel = hiltViewModel()
) {
    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.downloaded_models_title)) },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            )
        }
    ) { padding ->
        DownloadedLibraryContent(
            query = "", gridState = rememberLazyGridState(), viewModel = viewModel, modifier = Modifier.padding(padding),
            actions = LibraryActions(
                routes.text, routes.picture, routes.essential, onBrowse, onBrowsePictures, onSearchBrowse = null, onImport = null,
                onModelPage = routes.modelPage, pane = { selection, close -> LibraryPane(selection, routes, close) }
            )
        )
    }
}
