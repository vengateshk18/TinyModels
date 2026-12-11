package com.ai.tinymodels.feature.home

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.R
import com.ai.tinymodels.core.network.NetworkMonitor
import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.data.discover.DiscoverSource
import com.ai.tinymodels.data.discover.TodayPaper
import com.ai.tinymodels.feature.discover.PaperReadingPositions
import com.ai.tinymodels.feature.discover.PdfReadingPosition
import com.ai.tinymodels.feature.widget.TodayPaperWidget
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class TodayPaperState(val loading: Boolean = true, val paper: DiscoverEntry? = null)

@HiltViewModel
internal class TodayPaperViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val source: DiscoverSource,
    network: NetworkMonitor,
    positions: PaperReadingPositions
) : ViewModel() {
    val online = network.isOnline
    private val _state = MutableStateFlow(TodayPaperState())
    val state = _state.asStateFlow()
    val reading = combine(_state, positions.updates) { state, _ -> state.paper?.let { positions.position(it.id) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            online.collect { load(it) }
        }
        // The widget shows the same reading progress as this card, so redraw it when a page is saved.
        viewModelScope.launch {
            positions.updates.drop(1).collect { TodayPaperWidget.requestUpdate(context) }
        }
    }

    private suspend fun load(online: Boolean) {
        val before = _state.value.paper
        val paper = TodayPaper.load(source, online, System.currentTimeMillis())
        _state.update { it.copy(loading = false, paper = paper ?: it.paper) }
        if (paper != null && paper != before) TodayPaperWidget.requestUpdate(context)
    }

    suspend fun artwork(entry: DiscoverEntry): Bitmap? = source.thumbnail(entry, online.value, 1080)
}

/** Home card for the most upvoted paper of the day; hidden until a paper is available. */
@Composable
internal fun TodayPaperCard(onOpen: (String) -> Unit, viewModel: TodayPaperViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val reading by viewModel.reading.collectAsStateWithLifecycle()
    val online by viewModel.online.collectAsStateWithLifecycle()
    AnimatedVisibility(
        visible = state.loading || state.paper != null,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        Crossfade(state.paper, label = "Today's paper") { paper ->
            if (paper == null) TodayPaperSkeleton()
            else TodayPaperContent(paper, reading, online, viewModel::artwork) { onOpen(paper.id) }
        }
    }
}

@Composable
private fun TodayPaperContent(
    paper: DiscoverEntry,
    reading: PdfReadingPosition?,
    online: Boolean,
    artwork: suspend (DiscoverEntry) -> Bitmap?,
    onOpen: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val bitmap by produceState<Bitmap?>(null, paper.id, online) { value = artwork(paper) }
    val drift = rememberInfiniteTransition(label = "Paper artwork")
    // A slow Ken Burns drift keeps the small cover alive without pulling focus from the title.
    val zoom by drift.animateFloat(1.05f, 1.22f, infiniteRepeatable(tween(8_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "Artwork zoom")
    val pan by drift.animateFloat(-6f, 6f, infiniteRepeatable(tween(11_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "Artwork pan")
    var target by remember(paper.id) { mutableIntStateOf(0) }
    LaunchedEffect(paper.id) { target = paper.upvotes ?: 0 }
    val upvotes by animateIntAsState(target, tween(1_200), label = "Upvotes")
    val started = reading != null && reading.started

    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(92.dp).clip(RoundedCornerShape(16.dp))
                .background(Brush.linearGradient(listOf(colors.primaryContainer, colors.tertiaryContainer)))) {
                Crossfade(bitmap, Modifier.fillMaxSize(), label = "Paper cover") { image ->
                    if (image != null) {
                        Image(remember(image) { image.asImageBitmap() }, null,
                            Modifier.fillMaxSize().graphicsLayer {
                                scaleX = zoom; scaleY = zoom
                                translationX = pan * density
                            },
                            contentScale = ContentScale.Crop)
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.WorkspacePremium, null, tint = colors.onPrimaryContainer)
                        }
                    }
                }
                if (paper.upvotes != null) {
                    Surface(
                        modifier = Modifier.align(Alignment.BottomStart).padding(5.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = .55f),
                        contentColor = Color.White
                    ) {
                        Row(Modifier.padding(horizontal = 5.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.KeyboardArrowUp, null, Modifier.size(13.dp))
                            Text(upvotes.toString(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.WorkspacePremium, null, Modifier.size(14.dp), tint = colors.tertiary)
                    Text(stringResource(R.string.today_paper_title), style = MaterialTheme.typography.labelMedium,
                        color = colors.tertiary, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Text(paper.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                if (started) {
                    val shown by animateIntAsState((reading!!.progress * 100).toInt(), tween(900), label = "Paper progress")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LinearProgressIndicator(progress = { shown / 100f }, modifier = Modifier.weight(1f).height(4.dp))
                        Text("$shown%", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (started && !reading!!.finished) stringResource(R.string.today_paper_continue)
                        else stringResource(R.string.today_paper_read),
                        style = MaterialTheme.typography.labelLarge, color = colors.primary, modifier = Modifier.weight(1f)
                    )
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(16.dp), tint = colors.primary)
                }
            }
        }
    }
}

@Composable
private fun TodayPaperSkeleton() {
    val colors = MaterialTheme.colorScheme
    val shimmer = rememberInfiniteTransition(label = "Paper skeleton")
    val alpha by shimmer.animateFloat(.35f, .8f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "Skeleton alpha")
    Surface(shape = RoundedCornerShape(22.dp), color = colors.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(92.dp).background(colors.surfaceVariant.copy(alpha = alpha), RoundedCornerShape(16.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.fillMaxWidth(.5f).height(10.dp).background(colors.surfaceVariant.copy(alpha = alpha), RoundedCornerShape(8.dp)))
                Spacer(Modifier.fillMaxWidth(.95f).height(14.dp).background(colors.surfaceVariant.copy(alpha = alpha), RoundedCornerShape(8.dp)))
                Spacer(Modifier.fillMaxWidth(.7f).height(14.dp).background(colors.surfaceVariant.copy(alpha = alpha), RoundedCornerShape(8.dp)))
            }
        }
    }
}
