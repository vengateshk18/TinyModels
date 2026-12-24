package com.ai.tinymodels.feature.chat.components

import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.core.ui.tiny.Tiny
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.chat.model.ModelLoadProgress
import com.ai.tinymodels.feature.chat.model.ModelLoadVisual
import com.ai.tinymodels.feature.chat.model.loadingTipIndex
import com.ai.tinymodels.feature.chat.model.mascotMood
import com.ai.tinymodels.feature.chat.model.modelLoadVisual
import com.ai.tinymodels.feature.chat.model.modelLoadingDisplayName
import kotlinx.coroutines.delay

private val TIPS = intArrayOf(
    R.string.chat_loading_tip_private,
    R.string.chat_loading_tip_size,
    R.string.chat_loading_tip_battery,
)
private const val TIP_TICK_MS = 1_000L

/**
 * Non-dismissible dialog shown while a model loads, in chat and in games.
 *
 * "Tiny" the robot ([Tiny]) acts out what the engine is doing, and the bar stays honest:
 * measured progress while the engine reports milestones, indeterminate during the long blocking
 * load, full at READY. Motion is animation only, never invented progress.
 *
 * The ViewModel removes the dialog once the engine reaches Ready or Error.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelLoadingDialog(
    progress: ModelLoadProgress,
    /** Kept for API compatibility — always pass null (non-dismissible). */
    @Suppress("UNUSED_PARAMETER") onDismiss: (() -> Unit)? = null
) {
    val display by animateFloatAsState(
        targetValue = progress.progress.coerceIn(0f, 1f),
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "modelLoadDisplay"
    )
    val visual = modelLoadVisual(progress.progress, progress.stage)
    val mood = mascotMood(progress.progress, progress.stage)
    val elapsed by produceState(0L) {
        while (true) {
            delay(TIP_TICK_MS)
            value += TIP_TICK_MS
        }
    }
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enter.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow))
    }
    val scheme = MaterialTheme.colorScheme

    BasicAlertDialog(onDismissRequest = {}) {
        Surface(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .graphicsLayer {
                    val v = enter.value
                    alpha = v.coerceIn(0f, 1f)
                    scaleX = 0.9f + 0.1f * v
                    scaleY = 0.9f + 0.1f * v
                    translationY = (1f - v) * 24.dp.toPx()
                },
            shape = RoundedCornerShape(32.dp),
            color = scheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to scheme.primaryContainer.copy(alpha = 0.7f),
                            0.55f to Color.Transparent,
                        )
                    )
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Tiny(mood, Modifier.size(164.dp))

                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.chat_loading_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                Surface(shape = CircleShape, color = scheme.secondaryContainer) {
                    Text(
                        text = modelLoadingDisplayName(progress.modelId, progress.fileName),
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }

                Spacer(Modifier.height(20.dp))
                val bar = Modifier.fillMaxWidth().height(8.dp)
                when (visual) {
                    ModelLoadVisual.DETERMINATE -> LinearProgressIndicator(
                        progress = { display },
                        modifier = bar,
                        color = scheme.primary,
                        trackColor = scheme.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                    )
                    ModelLoadVisual.WORKING -> LinearProgressIndicator(
                        modifier = bar,
                        color = scheme.primary,
                        trackColor = scheme.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                    )
                    ModelLoadVisual.COMPLETE -> LinearProgressIndicator(
                        progress = { 1f },
                        modifier = bar,
                        color = scheme.primary,
                        trackColor = scheme.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedContent(
                        targetState = progress.stage,
                        transitionSpec = {
                            (fadeIn(tween(240)) + slideInVertically { it / 2 }) togetherWith
                                (fadeOut(tween(180)) + slideOutVertically { -it / 2 })
                        },
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        label = "loadStageText",
                    ) { stage ->
                        Text(
                            text = when (stage) {
                                ModelLoadProgress.LoadStage.INITIALIZING ->
                                    stringResource(R.string.chat_loading_stage_initializing)
                                ModelLoadProgress.LoadStage.LOADING_WEIGHTS ->
                                    stringResource(R.string.chat_loading_stage_weights)
                                ModelLoadProgress.LoadStage.READY ->
                                    stringResource(R.string.chat_loading_stage_ready)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (stage == ModelLoadProgress.LoadStage.READY) FontWeight.SemiBold else null,
                            color = if (stage == ModelLoadProgress.LoadStage.READY) scheme.primary
                            else scheme.onSurfaceVariant,
                        )
                    }
                    // A percentage only while the engine measures one; never an invented number.
                    AnimatedVisibility(visible = visual != ModelLoadVisual.WORKING) {
                        Text(
                            text = stringResource(
                                R.string.common_percent,
                                if (visual == ModelLoadVisual.COMPLETE) 100 else (display * 100).toInt(),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.primary,
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                AnimatedContent(
                    targetState = if (mood == TinyMood.CHEER) -1 else loadingTipIndex(elapsed, TIPS.size),
                    transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(250)) },
                    label = "loadTip",
                ) { index ->
                    Text(
                        text = if (index < 0) "" else stringResource(TIPS[index]),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
