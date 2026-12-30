package com.ai.tinymodels.feature.models.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ads.collectionAdEligible
import com.ai.tinymodels.core.common.AppError
import com.ai.tinymodels.core.network.NetworkErrorMapper
import com.ai.tinymodels.core.ui.components.ErrorState
import com.ai.tinymodels.core.ui.components.OfflineState
import com.ai.tinymodels.core.ui.components.PublisherLogo
import com.ai.tinymodels.core.ui.feed.FeedAnimation
import com.ai.tinymodels.core.ui.feed.FeedMessage
import com.ai.tinymodels.domain.model.ModelCollection
import com.ai.tinymodels.feature.models.CollectionsViewModel
import com.ai.tinymodels.feature.models.collections.CollectionsFeedState
import com.ai.tinymodels.feature.models.collections.CollectionsPhase

/** Width from which collections sit in two columns. */
private val TwoColumnWidth = 600.dp

/** Publishers' Hugging Face collections, listed only once one opens with a model this phone can run. */
@Composable
internal fun CollectionsScreen(onBack: () -> Unit, onCollectionClick: (String) -> Unit) {
    val viewModel: CollectionsViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectionsContent(
        state = state,
        onBack = onBack,
        onCollectionClick = onCollectionClick,
        onLoadMore = viewModel::loadMore,
        onRetry = viewModel::retry,
        onRetryUnchecked = viewModel::retryUnchecked,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CollectionsContent(
    state: CollectionsFeedState,
    onBack: () -> Unit,
    onCollectionClick: (String) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onRetryUnchecked: () -> Unit,
    title: String = stringResource(R.string.collections_title),
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val gridState = rememberLazyGridState()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        }
    ) { padding ->
        val layoutDirection = LocalLayoutDirection.current
        // The bottom inset goes into the list's own padding so cards scroll behind the navigation bar.
        val bottomInset = padding.calculateBottomPadding()
        Box(
            Modifier
                .fillMaxSize()
                .padding(
                    top = padding.calculateTopPadding(),
                    start = padding.calculateStartPadding(layoutDirection),
                    end = padding.calculateEndPadding(layoutDirection),
                )
        ) {
            Column(Modifier.fillMaxSize()) {
                state.rateLimitPauseSeconds?.let { seconds ->
                    Text(
                        text = stringResource(R.string.collections_rate_limit_wait, seconds),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                val uncheckedCount = rememberLatchedCount(state.unchecked.size)
                AnimatedVisibility(
                    visible = (state.phase == CollectionsPhase.Content || state.phase == CollectionsPhase.AwaitingMore) &&
                        state.unchecked.isNotEmpty(),
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    UncheckedNotice(count = uncheckedCount, onRetry = onRetryUnchecked)
                }
                Crossfade(targetState = state.phase, label = "collectionsPhase", modifier = Modifier.weight(1f)) { phase ->
                    Box(Modifier.fillMaxSize().padding(bottom = if (phase == CollectionsPhase.Content) 0.dp else bottomInset)) {
                        when (phase) {
                            CollectionsPhase.Loading -> FeedMessage(
                                animation = FeedAnimation.SEARCHING,
                                title = stringResource(R.string.collections_finding),
                                modifier = Modifier.align(Alignment.Center),
                            )
                            CollectionsPhase.Empty -> FeedMessage(
                                animation = FeedAnimation.EMPTY,
                                title = stringResource(R.string.collections_empty_title),
                                message = stringResource(R.string.collections_empty_message),
                                modifier = Modifier.align(Alignment.Center),
                            )
                            CollectionsPhase.AwaitingMore -> Column(
                                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    stringResource(
                                        R.string.collections_publishers_checked,
                                        state.checkedPublishers,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                FilledTonalButton(onClick = onLoadMore) {
                                    Text(stringResource(R.string.collections_load_more))
                                }
                            }
                            is CollectionsPhase.Failed -> CollectionsFailure(phase.error, onRetry)
                            CollectionsPhase.Content -> CollectionsGrid(
                                state = state,
                                gridState = gridState,
                                bottomInset = bottomInset,
                                onCollectionClick = onCollectionClick,
                                onLoadMore = onLoadMore,
                            )
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = state.checkingMore,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                val checking = stringResource(R.string.collections_checking)
                LinearProgressIndicator(
                    Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = checking }
                )
            }
        }
    }
}

/** The latest non-zero [count], so a notice keeps its text while it animates away. */
@Composable
private fun rememberLatchedCount(count: Int): Int {
    val latch = remember { IntArray(1) }
    if (count > 0) latch[0] = count
    return latch[0]
}

@Composable
private fun CollectionsFailure(error: AppError?, onRetry: () -> Unit) {
    when (error) {
        null -> OfflineState(
            onRetry = onRetry,
            title = stringResource(R.string.collections_unchecked_title),
            message = stringResource(R.string.collections_unchecked_message),
        )
        is AppError.NoConnection -> OfflineState(onRetry = onRetry)
        else -> ErrorState(message = stringResource(NetworkErrorMapper.friendlyMessageRes(error)), onRetry = onRetry)
    }
}

@Composable
private fun CollectionsGrid(
    state: CollectionsFeedState,
    gridState: LazyGridState,
    bottomInset: Dp,
    onCollectionClick: (String) -> Unit,
    onLoadMore: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val twoColumns = maxWidth >= TwoColumnWidth
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (twoColumns) 2 else 1),
            state = gridState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp + bottomInset),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            state.sections.forEach { section ->
                item(key = "publisher:${section.owner}", span = { GridItemSpan(maxLineSpan) }, contentType = "publisher") {
                    PublisherHeader(section.owner, Modifier.animateItem())
                }
                items(section.collections, key = { it.slug }, contentType = { "collection" }) { collection ->
                    CollectionCard(
                        collection = collection,
                        alignedHeight = twoColumns,
                        onClick = { onCollectionClick(collection.slug) },
                        modifier = Modifier.animateItem(fadeInSpec = tween(durationMillis = 360)),
                    )
                }
            }
            if (collectionAdEligible(state.collections.size)) {
                item(key = "collections-ad", span = { GridItemSpan(maxLineSpan) }, contentType = "native-ad") {
                    NativeAdSlot(AdPlacement.CollectionsList, verticalSpacing = 24.dp)
                }
            }
            if (state.loadMoreFailed || state.loadingMore || state.canLoadMore) {
                item(key = "footer", span = { GridItemSpan(maxLineSpan) }, contentType = "footer") {
                    CollectionsFooter(state, onLoadMore, Modifier.animateItem())
                }
            }
        }
    }
}

@Composable
private fun PublisherHeader(owner: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 2.dp)
            .semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PublisherLogo(owner, owner, size = 28.dp, shape = RoundedCornerShape(8.dp))
        Text(
            text = owner,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * One collection. In two columns, [alignedHeight] reserves two lines each for the title
 * and description so cards side by side line up.
 */
@Composable
private fun CollectionCard(
    collection: ModelCollection,
    alignedHeight: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = CardDefaults.shape
    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClickLabel = stringResource(R.string.collections_open), role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PublisherLogo(collection.owner, collection.owner)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = collection.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    minLines = if (alignedHeight) 2 else 1,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (alignedHeight || collection.description.isNotBlank()) {
                    Text(
                        text = collection.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        minLines = if (alignedHeight) 2 else 1,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = collection.owner,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun UncheckedNotice(count: Int, onRetry: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Outlined.CloudOff, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                text = pluralStringResource(R.plurals.collections_unchecked, count, count),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry) { Text(stringResource(R.string.common_retry)) }
        }
    }
}

private enum class FooterKind { FAILED, LOADING, LOAD_MORE }

@Composable
private fun CollectionsFooter(state: CollectionsFeedState, onLoadMore: () -> Unit, modifier: Modifier = Modifier) {
    val kind = when {
        state.loadMoreFailed -> FooterKind.FAILED
        state.loadingMore -> FooterKind.LOADING
        else -> FooterKind.LOAD_MORE
    }
    AnimatedContent(
        targetState = kind,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        contentAlignment = Alignment.Center,
        label = "collectionsFooter",
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
    ) { shown ->
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (shown) {
                FooterKind.FAILED -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Text(
                        text = stringResource(R.string.collections_load_more_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    TextButton(onClick = onLoadMore) { Text(stringResource(R.string.common_retry)) }
                }
                FooterKind.LOADING -> {
                    val loading = stringResource(R.string.collections_loading_more)
                    CircularProgressIndicator(
                        Modifier
                            .size(32.dp)
                            .semantics { contentDescription = loading }
                    )
                }
                FooterKind.LOAD_MORE -> FilledTonalButton(
                    onClick = onLoadMore,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.collections_load_more))
                }
            }
        }
    }
}
