package com.ai.tinymodels.feature.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.domain.games.XoGame
import com.ai.tinymodels.domain.games.XoResult
import com.ai.tinymodels.domain.model.modelFileDisplayName

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GamesScreen(
    onNewGame: () -> Unit,
    onOpenGame: (String) -> Unit,
    viewModel: GamesViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val safeInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.games_title)) }) },
        contentWindowInsets = safeInsets,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                text = { Text(stringResource(R.string.games_new)) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                onClick = onNewGame
            )
        }
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            val wide = maxWidth > maxHeight && maxWidth >= 540.dp
            val poster: @Composable () -> Unit = {
                Card(onClick = onNewGame, shape = PosterShape) {
                    PosterPanel(R.string.xo_game_name, R.string.xo_description, playable = true)
                }
            }
            val history: @Composable (Modifier) -> Unit = { modifier ->
                LazyColumn(modifier, contentPadding = PaddingValues(top = 8.dp, bottom = 94.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!wide) item { poster() }
                    item {
                        Text(stringResource(R.string.games_history), Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    if (state.deleteFailed) item { GamesNotice(R.string.games_delete_failed, error = true) }
                    when {
                        state.historyFailed -> item {
                            GamesNotice(R.string.games_history_error, R.string.games_retry, viewModel::refresh, error = true)
                        }
                        state.history == null -> item {
                            Box(Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                        state.history.isNullOrEmpty() -> item { GamesNotice(R.string.games_empty) }
                        else -> items(state.history.orEmpty(), key = { it.id }) { game ->
                            GameHistoryRow(game, onClick = { onOpenGame(game.id) }, onDelete = { deleteId = game.id },
                                deleteEnabled = !state.deleting, modifier = Modifier.animateItem())
                        }
                    }
                }
            }
            if (wide) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(Modifier.weight(.86f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) { poster() }
                history(Modifier.weight(1.14f))
            } else history(Modifier.fillMaxSize())
        }
    }
    deleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text(stringResource(R.string.games_delete_title)) },
            text = { Text(stringResource(R.string.games_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    deleteId = null
                    viewModel.delete(id)
                }) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteId = null }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}

private val PosterShape = CutCornerShape(topEnd = 24.dp, bottomStart = 12.dp)

@Composable
internal fun PosterPanel(title: Int, description: Int, playable: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().clip(PosterShape).background(colors.inverseSurface)) {
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
            XoPoster(Modifier.fillMaxHeight().fillMaxWidth(.42f).clipToBounds())
        }
        Column(Modifier.fillMaxWidth(.61f).padding(start = 18.dp, top = 18.dp, end = 6.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(title), color = colors.inverseOnSurface,
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black,
                letterSpacing = (-1).sp)
            Text(stringResource(description), color = colors.inverseOnSurface,
                style = MaterialTheme.typography.bodyMedium)
            if (playable) Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp), tint = colors.inversePrimary)
                Text(stringResource(R.string.xo_start), color = colors.inversePrimary,
                    style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun GameHistoryRow(
    game: XoGame,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    deleteEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val resources = LocalResources.current
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            Modifier.padding(start = 14.dp, top = 10.dp, end = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                PositionThumbnail(game.board, Modifier.size(54.dp).padding(8.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(game.model.fileName.modelFileDisplayName(), style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                AnimatedContent(game.board.result, label = "History result") { result ->
                    Text(
                        stringResource(if (result == XoResult.IN_PROGRESS) R.string.games_in_progress else result.label),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(Formatters.formatRelativeTime(game.updatedAt, resources),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onDelete, enabled = deleteEnabled) {
                Icon(Icons.Filled.DeleteOutline, stringResource(R.string.games_delete_title))
            }
        }
    }
}

@Composable
internal fun GamesNotice(message: Int, action: Int? = null, onAction: () -> Unit = {}, error: Boolean = false) {
    Surface(
        Modifier.fillMaxWidth(),
        color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (error) Icons.Filled.ErrorOutline else Icons.Filled.GridView, null, Modifier.size(20.dp))
                Text(stringResource(message), style = MaterialTheme.typography.bodyMedium)
            }
            if (action != null) Button(onClick = onAction) { Text(stringResource(action)) }
        }
    }
}

internal val XoResult.label: Int get() = when (this) {
    XoResult.IN_PROGRESS -> R.string.games_in_progress
    XoResult.HUMAN_WIN -> R.string.xo_you_win
    XoResult.MODEL_WIN -> R.string.xo_model_wins
    XoResult.DRAW -> R.string.xo_draw
}
