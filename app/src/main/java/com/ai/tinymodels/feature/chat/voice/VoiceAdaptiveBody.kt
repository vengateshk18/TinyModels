package com.ai.tinymodels.feature.chat.voice

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import com.ai.tinymodels.core.ui.tiny.LocalTinyLook
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.domain.model.TinyOutfit
import com.ai.tinymodels.core.ui.tiny.Tiny
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode

/**
 * All stages are measured below the model toolbar, after the parent has consumed
 * the display cutout and system bars. The controls never scroll with a transcript.
 */
@Composable
internal fun VoiceAdaptiveBody(
    visualState: VoiceVisualState,
    amplitude: Float,
    waveform: List<Float>,
    modifier: Modifier = Modifier,
    loadingModel: Boolean = false,
    searching: Boolean = false,
    recognizing: Boolean = false,
    queued: Boolean = false,
    inputError: Boolean = false,
    controls: @Composable () -> Unit,
    copy: @Composable (compact: Boolean) -> Unit
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.widthIn(max = 960.dp).fillMaxSize()) {
            val layout = VoiceBodyLayout(maxWidth.value.toInt(), maxHeight.value.toInt(), LocalDensity.current.fontScale)
            val compact = layout.compact
            val tight = maxHeight < 224.dp
            val narrow = maxWidth < 340.dp
            val orb: @Composable () -> Unit = {
                Box(contentAlignment = Alignment.Center) {
                    VoiceOrbVisualizer(visualState, amplitude, waveform, Modifier.graphicsLayer { alpha = .6f }, orbSize = layout.orbDp.dp)
                    val loudness by rememberUpdatedState(amplitude)
                    VoiceCharacter(visualState, Modifier.size((layout.orbDp * .9f).dp),
                        loadingModel, searching, recognizing, queued, inputError, energy = { loudness })
                }
            }

            if (layout.split) {
                Row(
                    Modifier.fillMaxSize().padding(
                        horizontal = if (maxWidth < 600.dp) 12.dp else 24.dp,
                        vertical = if (tight) 4.dp else 12.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (layout.orbDp > 0) {
                        Box(Modifier.weight(.41f).fillMaxHeight(), contentAlignment = Alignment.Center) { orb() }
                    }
                    Surface(
                        modifier = Modifier.weight(.59f).heightIn(max = 408.dp).fillMaxHeight(),
                        shape = RoundedCornerShape(if (compact) 26.dp else 34.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = .88f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .50f))
                    ) {
                        Column(
                            Modifier.padding(
                                horizontal = if (compact) 16.dp else 24.dp,
                                vertical = if (tight) 8.dp else 16.dp
                            ),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                copy(compact)
                            }
                            Spacer(Modifier.height(if (compact) 8.dp else 16.dp))
                            controls()
                        }
                    }
                }
            } else {
                Column(
                    Modifier.align(Alignment.Center).widthIn(max = 540.dp).fillMaxSize()
                        .padding(horizontal = if (narrow) 16.dp else 24.dp,
                            vertical = if (compact) 8.dp else 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (layout.orbDp > 0) {
                        Box(
                            modifier = Modifier.weight(if (compact) .40f else .56f).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) { orb() }
                    }
                    Box(
                        modifier = Modifier.weight(if (compact) .60f else .44f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) { copy(compact) }
                    Spacer(Modifier.height(if (compact) 8.dp else 16.dp))
                    controls()
                }
            }
        }
    }
}

@Composable
internal fun VoiceConversationCopy(
    captionVisible: Boolean,
    caption: VoiceCaption?,
    activeSpokenChunk: String,
    statusLabel: String?,
    showIdle: Boolean,
    compact: Boolean,
    captionScale: Float = 1f
) {
    // Keep status visible while waiting for the recognizer's first partial result.
    AnimatedVisibility(
        visible = captionVisible || statusLabel != null,
        enter = fadeIn(tween(300)), exit = fadeOut(tween(400))
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (statusLabel != null) {
                Text(
                    text = statusLabel,
                    style = if (captionVisible) MaterialTheme.typography.labelLarge
                        else MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (captionVisible && caption != null) {
                if (statusLabel != null) Spacer(Modifier.height(8.dp))
                // With reverse scrolling, the newest words remain in view as speech
                // arrives. Older lines remain accessible without moving the controls.
                VoiceFloatingCaption(
                    caption = caption, activeSpokenChunk = activeSpokenChunk, compact = compact, scale = captionScale,
                    modifier = Modifier.verticalScroll(rememberScrollState(), reverseScrolling = true)
                )
            }
        }
    }
    AnimatedVisibility(
        visible = showIdle && statusLabel == null && !captionVisible,
        enter = fadeIn(tween(300)), exit = fadeOut(tween(250))
    ) {
        VoiceGuidance(
            title = R.string.voice_mode_ready_title,
            subtitle = R.string.voice_mode_ready_hint,
            compact = compact
        )
    }
}

@Composable
private fun VoiceGuidance(title: Int, subtitle: Int, compact: Boolean, error: String? = null) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            stringResource(title), modifier = Modifier.semantics { heading() },
            style = if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            error ?: stringResource(subtitle),
            style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
            color = if (error == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun ModelSetupState(
    hasDownloadedModels: Boolean,
    isModelLoading: Boolean,
    onChooseModel: () -> Unit,
    onOpenModels: () -> Unit,
    onQuit: () -> Unit,
    modifier: Modifier = Modifier,
    modelError: String? = null
) {
    VoiceAdaptiveBody(
        visualState = if (isModelLoading) VoiceVisualState.THINKING else VoiceVisualState.IDLE,
        amplitude = if (isModelLoading) .35f else .10f,
        waveform = emptyList(),
        modifier = modifier,
        loadingModel = isModelLoading,
        inputError = modelError != null,
        controls = {
            if (isModelLoading) {
                // Model startup reports no stable percentage.
                LinearProgressIndicator(Modifier.fillMaxWidth(.65f))
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.chat_model_loading), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalIconButton(onClick = onQuit, modifier = Modifier.size(48.dp), shape = CircleShape) {
                        Icon(Icons.Filled.Close, stringResource(R.string.voice_mode_back))
                    }
                    Button(
                        modifier = Modifier.heightIn(min = 48.dp).weight(1f, fill = false),
                        onClick = if (hasDownloadedModels) onChooseModel else onOpenModels
                    ) {
                        Text(stringResource(if (hasDownloadedModels) R.string.voice_mode_choose_model
                            else R.string.voice_mode_no_model_action), textAlign = TextAlign.Center)
                    }
                }
            }
        }
    ) { compact ->
        VoiceGuidance(
            title = R.string.voice_mode_title,
            subtitle = if (hasDownloadedModels) R.string.voice_mode_subtitle else R.string.voice_mode_no_model,
            compact = compact,
            error = modelError?.takeUnless { isModelLoading || it.isBlank() }
        )
    }
}

// Render just the available space after the app toolbar and system bars.
@Composable
private fun VoicePreview(setup: Boolean = false, caption: String? = null) {
    TinyModelsTheme(ThemeMode.DARK, AppTheme.DRACULA, dynamicColor = false) {
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).background(
                Brush.radialGradient(
                    listOf(MaterialTheme.colorScheme.primary.copy(alpha = .10f), MaterialTheme.colorScheme.surface)
                )
            )
        ) {
            if (setup) {
                ModelSetupState(false, false, {}, {}, {}, Modifier.fillMaxSize())
            } else {
                val speaking = caption != null
                VoiceAdaptiveBody(
                    visualState = if (speaking) VoiceVisualState.SPEAKING else VoiceVisualState.IDLE,
                    amplitude = .45f, waveform = emptyList(), modifier = Modifier.fillMaxSize(),
                    controls = {
                        VoiceControlBar(
                            isListening = false, isVoiceProcessing = false, isStartingSpeech = false,
                            isGenerating = false, isSpeaking = speaking, micEnabled = true, amplitude = .45f,
                            waveform = emptyList(), onQuit = {}, onToggleVoice = {}
                        )
                    }
                ) { compact ->
                    VoiceConversationCopy(
                        captionVisible = speaking, caption = caption?.let { VoiceCaption(it, false, true) },
                        activeSpokenChunk = "", statusLabel = if (speaking) stringResource(R.string.voice_mode_speaking_title) else null,
                        showIdle = !speaking, compact = compact
                    )
                }
            }
        }
    }
}

@Preview(widthDp = 780, heightDp = 270)
@Composable
private fun VoiceLandscapeIdlePreview() = VoicePreview()

@Preview(widthDp = 580, heightDp = 220)
@Composable
private fun VoiceLandscapeSetupPreview() = VoicePreview(setup = true)

@Preview(widthDp = 740, heightDp = 236)
@Composable
private fun VoiceLandscapeCaptionPreview() =
    VoicePreview(caption = "For a morning walk, bring water, comfortable shoes, and a light jacket.")

@Preview(widthDp = 320, heightDp = 310, fontScale = 1.3f)
@Composable
private fun VoiceShortWindowPreview() = VoicePreview()

internal fun voiceCharacterMood(
    state: VoiceVisualState, loading: Boolean, searching: Boolean, recognizing: Boolean, queued: Boolean,
    inputError: Boolean = false
): TinyMood =
    when {
        loading -> TinyMood.READING
        state == VoiceVisualState.LISTENING -> TinyMood.LISTENING
        state == VoiceVisualState.SPEAKING -> TinyMood.TALKING
        searching -> TinyMood.CURIOUS
        recognizing -> TinyMood.READING
        queued -> TinyMood.SLEEPY
        state == VoiceVisualState.THINKING -> TinyMood.THINKING
        inputError -> TinyMood.CONFUSED
        else -> TinyMood.IDLE
    }

@Composable
private fun VoiceCharacter(
    state: VoiceVisualState, modifier: Modifier, loading: Boolean, searching: Boolean,
    recognizing: Boolean, queued: Boolean, inputError: Boolean, energy: () -> Float
) {
    val look = LocalTinyLook.current
    val mood = voiceCharacterMood(state, loading, searching, recognizing, queued, inputError)
    val outfit = when (mood) {
        TinyMood.CURIOUS -> TinyOutfit.GLASSES
        TinyMood.LISTENING -> TinyOutfit.HEADPHONES
        else -> look.outfit
    }
    Tiny(mood, modifier, look.copy(outfit = outfit), energy = energy)
}
