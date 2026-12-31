package com.ai.tinymodels.feature.chat.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Token
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.chat.model.ChatLayoutPolicy
import com.ai.tinymodels.feature.chat.model.ComposerAction
import com.ai.tinymodels.feature.chat.model.ComposerPolicy
import com.ai.tinymodels.feature.chat.model.ModelChipState
import com.ai.tinymodels.feature.chat.model.modelLoadingDisplayName

/** Keyboard and navigation insets belong to the room. This surface only sizes its own controls. */
@Composable
internal fun ChatComposerSurface(
    draft: MutableState<TextFieldValue>,
    model: ModelChipState,
    isModelReady: Boolean,
    /** Something from the + menu is on or attached. */
    optionsInUse: Boolean,
    action: ComposerAction,
    sendEnabled: Boolean,
    onOptions: () -> Unit,
    onChooseModel: (() -> Unit)?,
    onStartDictation: (() -> Unit)?,
    onPrimary: () -> Unit,
    voiceRmsDb: Float,
    voiceSpectrum: List<Float>,
    modifier: Modifier = Modifier,
    modelPickerLocked: Boolean = false,
    attachment: (@Composable () -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val recording = action == ComposerAction.FINISH_DICTATION
    val processing = action == ComposerAction.PROCESSING
    val busy = action != ComposerAction.SEND && action != ComposerAction.VOICE
    var focused by remember { mutableStateOf(false) }
    val edge by animateColorAsState(
        when {
            recording -> colors.primary
            focused -> colors.primary.copy(alpha = 0.5f)
            else -> colors.outlineVariant.copy(alpha = 0.55f)
        },
        label = "Composer focus"
    )
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        // Use the window height, not the IME-reduced height: do not move the active editor
        // to another composition when the keyboard appears on a portrait tablet.
        val inline = ComposerPolicy.inline(maxWidth.value.toInt(), LocalConfiguration.current.screenHeightDp)
        val compact = maxHeight < 184.dp || inline
        val selectorWidth = if (inline) (maxWidth * 0.27f).coerceAtMost(220.dp) else 230.dp
        val editor = @Composable { fieldModifier: Modifier ->
            if (recording || processing) {
                RecordingDisplay(processing, voiceRmsDb, voiceSpectrum, fieldModifier)
            } else {
                ChatDraftField(
                    draft = draft, ready = isModelReady, compact = compact,
                    onFocus = { focused = it }, onSend = { if (sendEnabled) onPrimary() },
                    modifier = fieldModifier
                )
            }
        }
        Surface(
            modifier = Modifier.widthIn(max = ChatLayoutPolicy.MAX_CONTENT_WIDTH_DP.dp)
                .fillMaxWidth().padding(start = 10.dp, top = if (compact) 3.dp else 8.dp, end = 10.dp, bottom = 8.dp),
            shape = RoundedCornerShape(28.dp),
            color = colors.surfaceContainer,
            border = BorderStroke(1.dp, edge)
        ) {
            Column(Modifier.padding(horizontal = 8.dp, vertical = if (compact) 4.dp else 8.dp)) {
                attachment?.invoke()
                if (!inline) editor(Modifier.fillMaxWidth())
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        RoundControl(
                            label = stringResource(R.string.chat_options_content_description),
                            background = if (optionsInUse) colors.secondaryContainer else colors.surfaceContainerHigh,
                            foreground = if (optionsInUse) colors.onSecondaryContainer else colors.onSurface,
                            enabled = !recording && !processing, onClick = onOptions
                        ) { Icon(Icons.Default.Add, contentDescription = null) }
                        if (optionsInUse) {
                            Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(8.dp).background(colors.primary, CircleShape))
                        }
                    }
                    val selectorModifier = if (inline) Modifier else Modifier.weight(1f)
                    if (onChooseModel != null) {
                        Box(selectorModifier) {
                            ComposerModelButton(
                                model = model,
                                enabled = modelPickerLocked || (!busy && model != ModelChipState.Loading),
                                onClick = onChooseModel, modifier = Modifier.widthIn(max = selectorWidth)
                            )
                        }
                    } else if (!inline) {
                        Box(Modifier.weight(1f))
                    }
                    if (inline) editor(Modifier.weight(1f))
                    if (onStartDictation != null && !recording && !processing) {
                        RoundControl(
                            label = stringResource(R.string.chat_room_dictation_start),
                            background = colors.surfaceContainerHigh, foreground = colors.onSurfaceVariant,
                            enabled = isModelReady && !busy, onClick = onStartDictation
                        ) { Icon(Icons.Default.Mic, contentDescription = null) }
                    }
                    PrimaryControl(action, sendEnabled, model != ModelChipState.Loading, onPrimary)
                }
            }
        }
    }
}

@Composable
private fun ChatDraftField(
    draft: MutableState<TextFieldValue>,
    ready: Boolean,
    compact: Boolean,
    onFocus: (Boolean) -> Unit,
    onSend: () -> Unit,
    modifier: Modifier
) {
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        value = draft.value, onValueChange = { draft.value = it },
        modifier = modifier.heightIn(min = 48.dp, max = if (compact) 96.dp else 160.dp)
            .onFocusChanged { onFocus(it.isFocused) },
        enabled = ready,
        maxLines = if (compact) 2 else 5,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { onSend() }),
        decorationBox = { inner ->
            Box(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
                if (draft.value.text.isEmpty()) {
                    Text(
                        stringResource(if (ready) R.string.chat_input_hint_ready else R.string.chat_input_hint_load_model),
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                inner()
            }
        }
    )
}

@Composable
private fun ComposerModelButton(
    model: ModelChipState,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier
) {
    val colors = MaterialTheme.colorScheme
    val name = when (model) {
        is ModelChipState.Ready -> modelLoadingDisplayName(model.modelId, model.fileName)
        ModelChipState.Loading -> stringResource(R.string.chat_model_loading)
        is ModelChipState.Error -> stringResource(R.string.chat_model_error)
        ModelChipState.NotSelected -> stringResource(R.string.chat_model_select)
    }
    val description = stringResource(R.string.chat_model_choose_content_description) + ": " + name
    Surface(
        onClick = onClick, enabled = enabled, shape = CircleShape,
        color = colors.surfaceContainerHigh, contentColor = colors.onSurface,
        modifier = modifier.heightIn(min = 48.dp).semantics { role = Role.Button; contentDescription = description }
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp).clearAndSetSemantics {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(Icons.Outlined.Token, null, Modifier.size(18.dp), tint = colors.primary)
            Text(
                name, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f, fill = false),
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun RoundControl(
    label: String,
    background: Color,
    foreground: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, enabled = enabled, shape = CircleShape,
        color = if (enabled) background else colors.surfaceContainerHigh,
        contentColor = if (enabled) foreground else colors.onSurfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.size(48.dp).semantics { role = Role.Button; contentDescription = label }
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun PrimaryControl(action: ComposerAction, canSend: Boolean, canOpenVoice: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(
        when (action) {
            ComposerAction.VOICE -> R.string.voice_mode_open
            ComposerAction.SEND -> R.string.chat_send_content_description
            ComposerAction.STOP -> R.string.chat_stop_generating_content_description
            ComposerAction.FINISH_DICTATION -> R.string.chat_room_dictation_stop
            ComposerAction.PROCESSING -> R.string.chat_voice_input_processing
            ComposerAction.COMPACTING -> R.string.chat_room_compacting
        }
    )
    if (action == ComposerAction.COMPACTING || action == ComposerAction.PROCESSING) {
        Box(
            Modifier.size(48.dp).semantics { contentDescription = label },
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
        return
    }
    val enabled = when (action) {
        ComposerAction.VOICE -> canOpenVoice
        ComposerAction.SEND -> canSend
        else -> true
    }
    val stopping = action == ComposerAction.STOP
    val background by animateColorAsState(if (stopping) colors.errorContainer else colors.primary, label = "Primary fill")
    val foreground by animateColorAsState(if (stopping) colors.onErrorContainer else colors.onPrimary, label = "Primary glyph")
    // Only the glyph animates. The existing target switches action and accessibility label atomically.
    RoundControl(label, background, foreground, enabled, onClick) {
        AnimatedContent(
            targetState = action,
            transitionSpec = {
                (fadeIn(tween(150)) + scaleIn(initialScale = 0.7f)) togetherWith
                    (fadeOut(tween(100)) + scaleOut(targetScale = 0.7f))
            }, label = "Composer action"
        ) { target ->
            when (target) {
                ComposerAction.VOICE -> AnimatedVoiceModeWaveform(
                    color = foreground, modifier = Modifier.size(34.dp), animated = enabled
                )
                ComposerAction.STOP -> Icon(Icons.Default.Stop, null)
                ComposerAction.FINISH_DICTATION -> Icon(Icons.Default.Check, null)
                else -> Icon(Icons.AutoMirrored.Filled.Send, null)
            }
        }
    }
}

@Composable
private fun RecordingDisplay(processing: Boolean, rmsDb: Float, spectrum: List<Float>, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(if (processing) R.string.chat_voice_input_processing else R.string.chat_voice_input_listening)
    Row(
        modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label, color = colors.onSurface, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(1f, fill = false), maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        if (!processing) {
            // Some recognizers only report amplitude. Preserve that actual signal over
            // time instead of inventing frequency content when PCM isn't available.
            var rmsHistory by remember { mutableStateOf(emptyList<Float>()) }
            LaunchedEffect(rmsDb, spectrum.isEmpty()) {
                rmsHistory = if (spectrum.isEmpty() && rmsDb.isFinite()) {
                    ComposerPolicy.appendRms(rmsHistory, rmsDb)
                } else emptyList()
            }
            val levels = spectrum.ifEmpty { rmsHistory }
            val count = ComposerPolicy.LEVEL_COUNT
            val bars = List(count) { i ->
                val level = levels.getOrNull(i - (count - levels.size)) ?: 0f
                animateFloatAsState(
                    targetValue = if (level.isFinite()) level.coerceIn(0f, 1f) else 0f,
                    animationSpec = tween(82), label = "Audio level"
                )
            }
            val brush = Brush.horizontalGradient(listOf(colors.primary, colors.tertiary, colors.primary))
            Canvas(Modifier.weight(1.8f).height(32.dp)) {
                val step = size.width / count
                bars.forEachIndexed { index, level ->
                    val x = step * (index + 0.5f)
                    val half = (size.height * 0.42f * level.value).coerceAtLeast(0.5.dp.toPx())
                    drawLine(
                        brush, Offset(x, center.y - half), Offset(x, center.y + half),
                        strokeWidth = (step * 0.58f).coerceAtMost(4.dp.toPx()), cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}
