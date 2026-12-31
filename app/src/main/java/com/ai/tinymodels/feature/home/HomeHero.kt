package com.ai.tinymodels.feature.home

import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.scaleIn
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.rememberHaptics
import com.ai.tinymodels.core.ui.tiny.TINY_SINK
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.core.ui.tiny.TinyStance
import com.ai.tinymodels.core.ui.tiny.tinyReaction
import com.ai.tinymodels.domain.tiny.TinyAction
import com.ai.tinymodels.domain.tiny.TinyDay
import com.ai.tinymodels.domain.tiny.TinyLine
import com.ai.tinymodels.domain.tiny.tinyLines
import com.ai.tinymodels.feature.tiny.TinyViewModel
import com.ai.tinymodels.feature.tiny.text
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.delay

/** How long a mood from something Tiny said lasts before it just stands there again. */
private const val MOOD_MS = 7_000L
/** Long enough to read a line twice. */
private const val LINE_MS = 9_000L
private const val REACTION_MS = 1_900L

/** The first card on Home on wide screens: Tiny stands on it, and a question typed here starts a new chat. */
@Composable
internal fun HomeHero(
    showTiny: Boolean, hot: Boolean, batteryLow: Boolean, canPaint: Boolean,
    modelLabel: String?, webSearch: Boolean,
    onAsk: (String) -> Unit, onVoice: () -> Unit, onDocuments: () -> Unit, onWebSearch: () -> Unit,
    onAction: (TinyAction) -> Unit
) {
    Column {
        if (showTiny) TinyRow(hot, batteryLow, canPaint, onAction)
        QuestionCard(modelLabel, webSearch, onAsk, onVoice, onDocuments, onWebSearch)
    }
}

/** What Tiny says and feels now. Every touch brings a reaction and then the next line. */
internal class TinyTalk(val line: TinyLine, val mood: TinyMood, val streak: Int, val touched: Boolean, val touch: () -> Unit)

@Composable
internal fun rememberTinyTalk(hot: Boolean, batteryLow: Boolean, canPaint: Boolean, /** Goes on to the next line without a touch. */ changes: Boolean = false, viewModel: TinyViewModel = hiltViewModel()): TinyTalk {
    val memory by viewModel.memory.collectAsStateWithLifecycle()
    val known = memory
    val lines = remember(known, hot, batteryLow, canPaint) {
        tinyLines(
            TinyDay(
                LocalTime.now().hour, LocalDate.now(), true, hot, batteryLow, known?.streak ?: 0, known?.solvedToday == true,
                // Not counted yet: do not suggest what may have been tried long ago.
                known?.progress?.documents ?: 1, known?.progress?.images ?: 1, canPaint
            )
        )
    }
    val haptics = rememberHaptics()
    var turn by rememberSaveable { mutableIntStateOf(0) }
    var touches by remember { mutableIntStateOf(0) }
    var reaction by remember { mutableStateOf<TinyMood?>(null) }
    val line = if (reaction == TinyMood.LOVE) TinyLine.TICKLE else lines[turn % lines.size]
    var mood by remember { mutableStateOf(line.mood) }
    LaunchedEffect(line) {
        mood = line.mood
        // Tired moods stay as long as their reason does.
        if (line.mood == TinyMood.SLEEPY) return@LaunchedEffect
        delay(MOOD_MS)
        mood = TinyMood.IDLE
    }
    val owner = LocalLifecycleOwner.current
    if (changes && changesByItself(line)) LaunchedEffect(line, turn, owner) {
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(LINE_MS)
            turn++
        }
    }
    LaunchedEffect(touches) {
        if (touches == 0) return@LaunchedEffect
        reaction = tinyReaction(touches - 1)
        delay(REACTION_MS)
        reaction = null
        turn++
    }
    return TinyTalk(line, reaction ?: mood, known?.streak ?: 0, touches > 0) {
        haptics.tick()
        touches++
    }
}

/** Tiny can be touched like a button, without a ripple around it. */
@Composable
internal fun Modifier.touchTiny(talk: TinyTalk): Modifier {
    val name = stringResource(R.string.tiny_name)
    val press = remember { MutableInteractionSource() }
    return clickable(press, null, onClickLabel = stringResource(R.string.tiny_touch), role = Role.Button, onClick = talk.touch)
        .semantics { contentDescription = name }
}

/**
 * What Tiny says, with Tiny next to it. Both have their own width in one row below the top bar, so they
 * cannot cover each other or the title, in any language and text size.
 */
@Composable
private fun TinyRow(hot: Boolean, batteryLow: Boolean, canPaint: Boolean, onAction: (TinyAction) -> Unit) {
    val talk = rememberTinyTalk(hot, batteryLow, canPaint)
    Row(Modifier.fillMaxWidth().padding(end = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
        // The room at the end is for the small puffs between the cloud and Tiny.
        Box(Modifier.weight(1f).padding(top = 8.dp, end = 14.dp, bottom = 14.dp), contentAlignment = Alignment.BottomEnd) {
            AnimatedContent(talk.line, transitionSpec = {
                (fadeIn(tween(220, 80)) + scaleIn(tween(260, 80), .85f, TransformOrigin(1f, .6f))) togetherWith fadeOut(tween(110)) using SizeTransform(clip = false)
            }, contentAlignment = Alignment.BottomEnd, label = "What Tiny says") { said ->
                val action = said.action
                CloudBubble(if (action == null) null else ({ onAction(action) })) {
                    Text(
                        said.text(talk.streak), Modifier.weight(1f, fill = false).semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
                    )
                    if (action != null) Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        StageTiny("hero", talk.mood, Modifier.standOnNext().size(112.dp).touchTiny(talk), TinyStance.ON_EDGE)
    }
}

/** Leaves out the empty strip below the soles, so Tiny stands exactly on what follows. */
private fun Modifier.standOnNext() = layout { measurable, constraints ->
    val placed = measurable.measure(constraints)
    layout(placed.width, (placed.height * (1 - TINY_SINK)).toInt()) { placed.place(0, 0) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuestionCard(
    modelLabel: String?, webSearch: Boolean, onAsk: (String) -> Unit, onVoice: () -> Unit, onDocuments: () -> Unit, onWebSearch: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var question by rememberSaveable { mutableStateOf("") }
    val send = { onAsk(question.trim()); question = "" }
    val fill = Brush.linearGradient(listOf(colors.primaryContainer, lerp(colors.primaryContainer, colors.secondaryContainer, .32f)))
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Column(Modifier.background(fill).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (modelLabel != null) Text(
                stringResource(R.string.home_next_chat_uses, modelLabel), style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Row(
                Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(28.dp)).heightIn(min = 56.dp).padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val hint = stringResource(R.string.home_ask_hint)
                BasicTextField(
                    question, { question = it }, Modifier.weight(1f).padding(vertical = 10.dp).semantics { contentDescription = hint },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface), cursorBrush = SolidColor(colors.primary), maxLines = 4,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    decorationBox = { field ->
                        if (question.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        field()
                    }
                )
                if (question.isEmpty()) IconButton(onVoice) { Icon(Icons.Filled.Mic, stringResource(R.string.home_quick_voice), tint = colors.onSurfaceVariant) }
                FilledIconButton(send, Modifier.size(44.dp)) {
                    Icon(Icons.Filled.ArrowUpward, stringResource(if (question.isBlank()) R.string.home_new_chat else R.string.home_ask_send))
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroChip(Icons.Filled.GraphicEq, stringResource(R.string.home_chip_talk), onVoice)
                HeroChip(Icons.Filled.Description, stringResource(R.string.home_chip_document), onDocuments)
                HeroChip(if (webSearch) Icons.Filled.TravelExplore else Icons.Filled.Lock, stringResource(R.string.home_chip_web), onWebSearch)
            }
        }
    }
}

@Composable
private fun HeroChip(icon: ImageVector, label: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick, shape = CircleShape, color = colors.surface.copy(alpha = .4f), contentColor = colors.onPrimaryContainer) {
        Row(Modifier.heightIn(min = 40.dp).padding(horizontal = 13.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}
