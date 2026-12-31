package com.ai.tinymodels.feature.games

import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ads.TopAd
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.server.serverAwareModelPicker
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.chess.PieceKind
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.modelFileDisplayName
import com.ai.tinymodels.feature.home.ModelAvatarBadge
import com.ai.tinymodels.feature.chat.components.ModelFilePickerSheet
import kotlinx.coroutines.delay

/** One option in a [ChoiceCards] row. */
internal data class SetupChoice<T>(val value: T, val label: String, val icon: @Composable (Color) -> Unit)

/**
 * A model made for one game. It comes first and is chosen by itself; [ready] once it can play. [card] draws
 * it, and [others] introduces the player's own chat models below it.
 */
internal class SpecialOpponent(
    val model: GameModelFile, val ready: Boolean, val others: Int, val card: @Composable (selected: Boolean, select: () -> Unit) -> Unit
)

/**
 * Setup for every game: a hero, how to play, the opponent model as selectable cards,
 * game-specific options, and a Start button pinned to the bottom.
 */
@Composable
internal fun GameSetupLayout(
    tile: GameTile,
    files: List<DownloadedModelFile>?,
    filesFailed: Boolean,
    busy: Boolean,
    error: Int?,
    onBrowseModels: () -> Unit,
    onRefreshFiles: () -> Unit,
    onStart: (GameModelFile?) -> Unit,
    rules: Int? = null,
    modelOptional: Boolean = false,
    startEnabled: Boolean = true,
    busyLabel: Int = R.string.chat_loading_title,
    optionsTitle: Int = R.string.games_setup_options,
    special: SpecialOpponent? = null,
    options: (@Composable () -> Unit)? = null
) {
    var wantsSpecial by rememberSaveable { mutableStateOf(true) }
    val useSpecial = special != null && wantsSpecial
    var modelId by rememberSaveable { mutableStateOf<String?>(null) }
    var fileName by rememberSaveable { mutableStateOf<String?>(null) }
    var useModel by rememberSaveable { mutableStateOf(true) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val server = currentGameServer()
    val chooseModel = serverAwareModelPicker(server.managed) { showPicker = true }
    LaunchedEffect(server.managed) { if (server.managed) showPicker = false }
    val available = files.orEmpty()
    val selected = if (server.managed) server.file else
        available.firstOrNull { it.modelId == modelId && it.fileName == fileName } ?: available.firstOrNull()
    val playingWithoutModel = modelOptional && (!useModel || !server.managed && selected == null)
    val selection = if (useSpecial) special.model.takeIf { special.ready }
        else selected?.takeUnless { playingWithoutModel }?.let { GameModelFile(it.modelId, it.fileName) }
    val canStart = startEnabled && !busy && (selection != null || playingWithoutModel)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compactStart = GameLayoutSpec.compactStartBar(maxHeight.value)
        Column(Modifier.fillMaxSize()) {
            AdaptiveGamePanes(
                modifier = Modifier.weight(1f),
                stackedWidth = 560.dp,
                primary = { viewport ->
                    if (viewport == null) TopAd(AdPlacement.GameSetup, eligible = !busy)
                    Rise(0) { SetupHero(tile) }
                    if (viewport != null) Rise(4) { HowToPlayCard(tile, rules) }
                },
                secondary = { wide ->
                    if (wide) TopAd(AdPlacement.GameSetup, eligible = !busy)
                    Rise(2) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            StepHeader(1, R.string.games_setup_opponent)
                            special?.card?.invoke(useSpecial) { wantsSpecial = true }
                            if (special != null && selected != null) Text(
                                stringResource(special.others), Modifier.padding(start = 4.dp, top = 4.dp),
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            when {
                                // Nothing else is needed to play.
                                special != null && selected == null -> Unit
                                modelOptional && !useModel -> GamesNotice(R.string.games_no_model)
                                server.managed && selected == null -> GamesNotice(
                                    R.string.games_server_model_locked, R.string.games_setup_change, chooseModel
                                )
                                !server.managed && filesFailed -> GamesNotice(R.string.games_models_error, R.string.games_retry, onRefreshFiles, error = true)
                                !server.managed && files == null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator()
                                }
                                !server.managed && available.isEmpty() -> GamesNotice(
                                    if (modelOptional) R.string.games_setup_no_model_optional else R.string.games_need_model,
                                    R.string.games_browse_models, onBrowseModels
                                )
                                selected != null -> AnimatedContent(selected, label = "Chosen model", transitionSpec = {
                                    (slideInVertically { it / 3 } + fadeIn()) togetherWith (slideOutVertically { -it / 3 } + fadeOut())
                                }) { file ->
                                    SelectedModelCard(
                                        file = file,
                                        canChange = !server.managed && available.size > 1,
                                        serverManaged = server.managed,
                                        enabled = !busy,
                                        picked = !useSpecial,
                                        onChange = { if (useSpecial) wantsSpecial = false else chooseModel() }
                                    )
                                }
                            }
                            if (modelOptional && (server.managed || available.isNotEmpty() || !useModel)) {
                                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Text(stringResource(R.string.games_quiz_use_model), Modifier.weight(1f),
                                            style = MaterialTheme.typography.bodyMedium)
                                        Switch(checked = useModel, onCheckedChange = { useModel = it }, enabled = !busy)
                                    }
                                }
                            }
                        }
                    }
                    if (options != null) Rise(3) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            StepHeader(2, optionsTitle)
                            options()
                        }
                    }
                    if (!wide) Rise(4) { HowToPlayCard(tile, rules) }
                    NativeAdSlot(AdPlacement.GameSetup, eligible = !busy, verticalSpacing = 0.dp)
                    AnimatedVisibility(error != null) {
                        GamesNotice(error ?: R.string.games_retry, error = true)
                    }
                    Spacer(Modifier.height(4.dp))
                }
            )
            StartBar(enabled = canStart, busy = busy, busyLabel = busyLabel, compact = compactStart) {
                onStart(selection)
            }
        }
    }
    if (showPicker && !server.managed) {
        ModelFilePickerSheet(
            available,
            activeModelId = selected?.modelId,
            activeFileName = selected?.fileName,
            onSelect = { id, file -> modelId = id; fileName = file; showPicker = false },
            onDismiss = { showPicker = false }
        )
    }
}

/** Three steps for playing [tile] with the model, plus the game's own note (such as English-only words). */
@Composable
private fun HowToPlayCard(tile: GameTile, note: Int?) {
    val colors = MaterialTheme.colorScheme
    val steps = when (tile) {
        GameTile.XO -> listOf(R.string.xo_howto_1, R.string.xo_howto_2, R.string.xo_howto_3)
        GameTile.CONNECT_FOUR -> listOf(R.string.c4_howto_1, R.string.c4_howto_2, R.string.c4_howto_3)
        GameTile.WORDS -> listOf(R.string.words_howto_1, R.string.words_howto_2, R.string.words_howto_3)
        GameTile.RIDDLES -> listOf(R.string.riddles_howto_1, R.string.riddles_howto_2, R.string.riddles_howto_3)
        GameTile.TWENTY_QUESTIONS -> listOf(R.string.twenty_howto_1, R.string.twenty_howto_2, R.string.twenty_howto_3)
        GameTile.CHESS -> listOf(R.string.chess_howto_1, R.string.chess_howto_2, R.string.chess_howto_3)
        GameTile.PAPER_QUIZ -> listOf(R.string.quiz_howto_1, R.string.quiz_howto_2, R.string.quiz_howto_3)
    }
    Surface(shape = RoundedCornerShape(20.dp), color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .6f))) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(30.dp).clip(CircleShape).background(colors.secondary.copy(alpha = .18f)),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Lightbulb, null, Modifier.size(17.dp), tint = colors.secondary)
                }
                Text(stringResource(R.string.games_setup_how_to_play), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            }
            steps.forEachIndexed { index, step -> HowToStep(index, step, last = index == steps.lastIndex) }
            if (note != null) {
                Text(stringResource(note), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 40.dp))
            }
        }
    }
}

/** A numbered step whose badge pops in after the previous one, joined by a short line. */
@Composable
private fun HowToStep(index: Int, text: Int, last: Boolean) {
    val colors = MaterialTheme.colorScheme
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(350L + index * 160L)
        pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(28.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }.clip(CircleShape)
                .background(Brush.linearGradient(listOf(colors.primary, lerp(colors.primary, colors.tertiary, .6f)))),
                contentAlignment = Alignment.Center) {
                Text((index + 1).toString(), color = colors.onPrimary, style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Black)
            }
            if (!last) Box(Modifier.padding(top = 4.dp).size(width = 2.dp, height = 14.dp)
                .graphicsLayer { alpha = pop.value.coerceIn(0f, 1f) }.background(colors.outlineVariant))
        }
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)
            .graphicsLayer {
                alpha = pop.value.coerceIn(0f, 1f)
                translationX = (1f - pop.value.coerceIn(0f, 1f)) * 16f * density
            })
    }
}

/** The chosen model; tapping it, or Change, opens the model sheet when more than one is downloaded. */
@Composable
private fun SelectedModelCard(file: DownloadedModelFile, canChange: Boolean, serverManaged: Boolean, enabled: Boolean, picked: Boolean, onChange: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val resources = LocalResources.current
    val name = file.fileName.modelFileDisplayName()
    Surface(
        onClick = onChange,
        enabled = serverManaged || enabled && (canChange || !picked),
        shape = RoundedCornerShape(20.dp),
        color = if (enabled && picked) colors.primaryContainer.copy(alpha = .45f) else colors.surfaceContainer,
        border = BorderStroke(if (enabled && picked) 2.dp else 1.dp, if (enabled && picked) colors.primary else colors.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ModelAvatarBadge(file.modelId, size = 46.dp, displayName = name)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(
                        file.sizeBytes.takeIf { it > 0 }?.let { Formatters.formatBytes(it, resources) },
                        file.format.name
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant
                )
                if (!serverManaged) {
                    Text(stringResource(R.string.games_setup_model_hint), style = MaterialTheme.typography.labelSmall,
                        color = colors.primary)
                }
            }
            if (canChange && picked) {
                Surface(shape = RoundedCornerShape(50), color = colors.primary, contentColor = colors.onPrimary) {
                    Row(Modifier.padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.games_setup_change), style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold)
                        Icon(Icons.Filled.UnfoldMore, null, Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

/** Fades and lifts each setup section in turn when the screen opens. */
@Composable
private fun Rise(order: Int, content: @Composable () -> Unit) {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(order * 70L)
        appear.animateTo(1f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow))
    }
    Box(Modifier.graphicsLayer {
        alpha = appear.value.coerceIn(0f, 1f)
        translationY = (1f - appear.value) * 28f * density
    }) { content() }
}

/** Compact poster: the game icon floats inside a glowing disc next to the title. */
@Composable
private fun SetupHero(tile: GameTile) {
    val colors = MaterialTheme.colorScheme
    val loop = rememberInfiniteTransition(label = "Setup hero")
    val float by loop.animateFloat(-5f, 5f, infiniteRepeatable(tween(2_200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "Hero float")
    val spin by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(9_000, easing = LinearEasing)), label = "Hero ring")
    Box(Modifier.fillMaxWidth().clip(CutCornerShape(topEnd = 24.dp, bottomStart = 12.dp))
        .background(Brush.linearGradient(listOf(colors.inverseSurface, lerp(colors.inverseSurface, colors.primary, .28f))))) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(tile.title), color = colors.inverseOnSurface, style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black, letterSpacing = (-.5).sp, modifier = Modifier.semantics { heading() })
                Text(stringResource(tile.description), color = colors.inverseOnSurface.copy(alpha = .85f),
                    style = MaterialTheme.typography.bodyMedium)
            }
            Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                val ring = colors.inversePrimary
                Canvas(Modifier.fillMaxSize().graphicsLayer { rotationZ = spin }) {
                    drawCircle(Brush.sweepGradient(listOf(Color.Transparent, ring.copy(alpha = .8f), Color.Transparent)),
                        style = Stroke(3.dp.toPx()))
                }
                Box(Modifier.size(66.dp).clip(CircleShape).background(ring.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
                    if (tile == GameTile.XO) XoPoster(Modifier.size(56.dp).graphicsLayer { translationY = float * density })
                    else if (tile == GameTile.CHESS) ChessPieceIcon(PieceKind.KNIGHT, true, Modifier.size(58.dp).graphicsLayer { translationY = float * density })
                    else Icon(tile.icon, null, Modifier.size(38.dp).graphicsLayer { translationY = float * density }, tint = ring)
                }
            }
        }
    }
}

@Composable
private fun StepHeader(number: Int, title: Int) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(colors.primary), contentAlignment = Alignment.Center) {
            Text(number.toString(), color = colors.onPrimary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black)
        }
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() })
    }
}

/** Equal-width option cards; the picked one grows a little, fills with color and shows a check. */
@Composable
internal fun <T> ChoiceCards(choices: List<SetupChoice<T>>, selected: T?, enabled: Boolean, onSelect: (T) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        choices.forEach { choice ->
            val picked = choice.value == selected
            val scale by animateFloatAsState(if (picked) 1.04f else 1f,
                spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), label = "Choice scale")
            val fill by animateColorAsState(if (picked) colors.primaryContainer else colors.surfaceContainer, tween(220),
                label = "Choice fill")
            val ink by animateColorAsState(if (picked) colors.primary else colors.onSurfaceVariant, tween(220), label = "Choice ink")
            Box(Modifier.weight(1f).graphicsLayer { scaleX = scale; scaleY = scale }) {
                Surface(
                    modifier = Modifier.fillMaxWidth()
                        .selectable(selected = picked, enabled = enabled, role = Role.RadioButton) { onSelect(choice.value) },
                    shape = RoundedCornerShape(18.dp),
                    color = fill,
                    border = BorderStroke(if (picked) 2.dp else 1.dp, if (picked) colors.primary else colors.outlineVariant)
                ) {
                    Column(Modifier.padding(vertical = 16.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) { choice.icon(ink) }
                        Text(choice.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center, maxLines = 2)
                    }
                }
                androidx.compose.animation.AnimatedVisibility(picked, modifier = Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp),
                    enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn(), exit = scaleOut() + fadeOut()) {
                    Box(Modifier.size(22.dp).clip(CircleShape).background(colors.primary), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Check, null, Modifier.size(14.dp), tint = colors.onPrimary)
                    }
                }
            }
        }
    }
}

/** Pinned Start button with a soft breathing glow while it is ready, and a spinner while the model loads. */
@Composable
private fun StartBar(enabled: Boolean, busy: Boolean, busyLabel: Int, compact: Boolean, onClick: () -> Unit) {
    val barHeight = if (compact) 48.dp else 56.dp
    val colors = MaterialTheme.colorScheme
    val glow = rememberInfiniteTransition(label = "Start glow")
    val pulse by glow.animateFloat(0f, 1f, infiniteRepeatable(tween(1_600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "Start pulse")
    Surface(color = colors.surface, tonalElevation = 3.dp, shadowElevation = 8.dp) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = if (compact) 6.dp else 12.dp),
            contentAlignment = Alignment.Center) {
            Box(Modifier.widthIn(max = 560.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (enabled) {
                    Box(Modifier.matchParentSize().graphicsLayer {
                        scaleX = 1f + .03f * pulse
                        scaleY = 1f + .12f * pulse
                        alpha = .45f * (1f - pulse)
                    }.clip(RoundedCornerShape(50)).background(colors.primary))
                }
                val gradient = Brush.horizontalGradient(
                    if (enabled || busy) listOf(colors.primary, lerp(colors.primary, colors.tertiary, .55f))
                    else listOf(colors.surfaceVariant, colors.surfaceVariant)
                )
                Surface(
                    onClick = onClick,
                    enabled = enabled,
                    shape = RoundedCornerShape(50),
                    color = Color.Transparent,
                    modifier = Modifier.fillMaxWidth().heightIn(min = barHeight)
                ) {
                    Box(Modifier.fillMaxWidth().heightIn(min = barHeight).background(gradient), contentAlignment = Alignment.Center) {
                        AnimatedContent(busy, label = "Start label", transitionSpec = {
                            (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
                        }) { loading ->
                            val ink = if (enabled || loading) colors.onPrimary else colors.onSurfaceVariant
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = ink, strokeWidth = 2.5.dp)
                                else Icon(Icons.Filled.PlayArrow, null, Modifier.size(24.dp), tint = ink)
                                Text(stringResource(if (loading) busyLabel else R.string.xo_start), color = ink,
                                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
