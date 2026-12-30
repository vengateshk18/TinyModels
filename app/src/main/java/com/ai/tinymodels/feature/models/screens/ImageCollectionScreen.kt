package com.ai.tinymodels.feature.models.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.AppError
import com.ai.tinymodels.core.network.NetworkErrorMapper
import com.ai.tinymodels.core.ui.components.EmptyState
import com.ai.tinymodels.core.ui.components.ErrorState
import com.ai.tinymodels.core.ui.components.OfflineState
import com.ai.tinymodels.core.ui.feed.FeedAnimation
import com.ai.tinymodels.core.ui.feed.FeedMessage
import com.ai.tinymodels.feature.models.ImageBrowseOptions
import com.ai.tinymodels.feature.models.ImageCollectionViewModel
import com.ai.tinymodels.feature.models.ImageCollectionsViewModel
import com.ai.tinymodels.feature.models.ImageModelListCard
import com.ai.tinymodels.feature.models.imageCommunityRows

/** Image model collections, listed only once one of their models is found to run in Image Studio. */
@Composable
internal fun ImageCollectionsScreen(onBack: () -> Unit, onCollectionClick: (String) -> Unit) {
    val viewModel: ImageCollectionsViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectionsContent(
        state = state, onBack = onBack, onCollectionClick = onCollectionClick, onLoadMore = viewModel::retry,
        onRetry = viewModel::retry, onRetryUnchecked = viewModel::retry, title = stringResource(R.string.image_collections_title),
    )
}

/** The models of one collection that run on phones, with the same cards as the image model list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImageCollectionScreen(onBack: () -> Unit, onModel: (String) -> Unit) {
    val viewModel: ImageCollectionViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(state.content?.collection?.title ?: stringResource(R.string.image_collections_title), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) }
                },
            )
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            val columns = ModelsTabLayout.columns(maxWidth)
            // Every file in a collection was checked already, so nothing is filtered out here.
            val rows = imageCommunityRows(state.content?.models.orEmpty(), emptySet(), emptySet(), Int.MAX_VALUE, ImageBrowseOptions())
            val error = state.error
            when {
                state.loading -> FeedMessage(FeedAnimation.SEARCHING, stringResource(R.string.models_image_hub_checking))
                error is AppError.NoConnection -> OfflineState(onRetry = viewModel::load)
                error != null -> ErrorState(stringResource(NetworkErrorMapper.friendlyMessageRes(error)), onRetry = viewModel::load)
                rows.isEmpty() -> EmptyState(stringResource(R.string.models_collection_empty_title), message = stringResource(R.string.models_collection_empty_message))
                else -> LazyVerticalGrid(
                    GridCells.Fixed(columns), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(rows, key = { it.route }) { row -> ImageModelListCard(row, { onModel(row.route) }) }
                }
            }
        }
    }
}
