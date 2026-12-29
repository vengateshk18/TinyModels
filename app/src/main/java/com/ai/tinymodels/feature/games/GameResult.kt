package com.ai.tinymodels.feature.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.rememberHaptics
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.feature.tiny.tinyMood
import kotlinx.coroutines.delay

/** Lets the last piece land and the winning line light up first. */
private const val SETTLE_MS = 1_100L

/**
 * The end of a game. The result opens in a dialog once, after the last move has been seen. The screen below keeps
 * only the board and the way on; the dialog can be opened again from there.
 */
@Composable
internal fun GameResult(id: String?, outcome: GameOutcome, title: String, detail: String?, onPlayAgain: () -> Unit) {
    if (outcome == GameOutcome.IN_PROGRESS) return
    var open by rememberSaveable(id) { mutableStateOf(false) }
    var announced by rememberSaveable(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        if (announced) return@LaunchedEffect
        delay(SETTLE_MS)
        announced = true
        open = true
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ open = true }, Modifier.weight(1f).heightIn(min = 50.dp)) {
            Icon(Icons.Filled.Visibility, null, Modifier.size(20.dp))
            Text(stringResource(R.string.games_show_result), Modifier.padding(start = 8.dp), textAlign = TextAlign.Center)
        }
        Button(onPlayAgain, Modifier.weight(1f).heightIn(min = 50.dp)) {
            Icon(Icons.Filled.Replay, null, Modifier.size(20.dp))
            Text(stringResource(R.string.xo_play_again), Modifier.padding(start = 8.dp), textAlign = TextAlign.Center)
        }
    }
    if (open) ResultDialog(outcome, title, detail, onDismiss = { open = false }) {
        Button({ open = false; onPlayAgain() }, Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Replay, null)
            Text(stringResource(R.string.xo_play_again), Modifier.padding(start = 8.dp))
        }
    }
}

/** Tiny and the words side by side when the window is wide and low, one above the other otherwise. */
@Composable
internal fun ResultDialog(outcome: GameOutcome, title: String, detail: String?, onDismiss: () -> Unit, actions: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    val scale = remember { Animatable(.7f) }
    LaunchedEffect(Unit) {
        if (outcome == GameOutcome.WIN) haptics.success()
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
    }
    val words: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            actions()
            TextButton(onDismiss) { Text(stringResource(R.string.common_close)) }
        }
    }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.Center) {
            val beside = maxWidth > maxHeight && maxHeight < 480.dp
            Box(Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }) {
                Surface(
                    Modifier.widthIn(max = if (beside) 600.dp else 380.dp), shape = RoundedCornerShape(28.dp),
                    color = when (outcome) {
                        GameOutcome.WIN -> colors.primaryContainer
                        GameOutcome.DRAW -> colors.secondaryContainer
                        else -> colors.surfaceContainerHigh
                    }
                ) {
                    val scroll = Modifier.verticalScroll(rememberScrollState())
                    if (beside) Row(scroll.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Tiny(outcome.tinyMood, Modifier.size(140.dp))
                        Box(Modifier.weight(1f)) { words() }
                    } else Column(scroll.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Tiny(outcome.tinyMood, Modifier.size(150.dp))
                        words()
                    }
                }
                if (outcome == GameOutcome.WIN) Confetti(Modifier.matchParentSize())
            }
        }
    }
}
