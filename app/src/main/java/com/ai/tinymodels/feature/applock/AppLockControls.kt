package com.ai.tinymodels.feature.applock

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ai.tinymodels.R

@Composable
internal fun IntroFeatures(compact: Boolean) {
    Column(
        Modifier.widthIn(max = 384.dp).fillMaxWidth().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 10.dp)
    ) {
        Feature(Icons.Outlined.Bolt, R.string.app_lock_quick, R.string.app_lock_quick_body, compact)
        Feature(Icons.Outlined.VerifiedUser, R.string.app_lock_privacy, R.string.app_lock_privacy_body, compact)
        Feature(Icons.Outlined.LockClock, R.string.app_lock_protection, R.string.app_lock_protection_body, compact)
    }
}

@Composable
private fun Feature(icon: ImageVector, title: Int, subtitle: Int, compact: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .background(
                Brush.horizontalGradient(listOf(colors.surfaceContainerHigh, colors.surfaceContainer)),
                RoundedCornerShape(18.dp)
            )
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 12.dp, vertical = if (compact) 8.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            Modifier.size(if (compact) 39.dp else 44.dp)
                .background(colors.primaryContainer, RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, Modifier.size(25.dp), tint = colors.onPrimaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), color = colors.onSurface, fontSize = 15.sp,
                lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(stringResource(subtitle), color = colors.onSurfaceVariant, fontSize = 14.sp, lineHeight = 19.sp)
        }
    }
}

@Composable
internal fun LockPrimary(label: Int, enabled: Boolean, onClick: () -> Unit) {
    val palette = appLockPalette()
    val colors = palette.scheme
    val gradient = remember(palette) { Brush.linearGradient(palette.action) }
    val shape = RoundedCornerShape(28.dp)
    Box(
        Modifier.widthIn(max = 388.dp).fillMaxWidth().padding(horizontal = 20.dp)
            .graphicsLayer { alpha = if (enabled) 1f else .55f }
            .drawBehind {
                drawRoundRect(
                    colors.primary.copy(alpha = .12f), topLeft = Offset(-6.dp.toPx(), -3.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(size.width + 12.dp.toPx(), size.height + 10.dp.toPx()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(36.dp.toPx())
                )
            }
            .clip(shape).background(gradient).border(1.dp, colors.onPrimary.copy(alpha = .35f), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp).padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(stringResource(label), textAlign = TextAlign.Center, color = palette.actionContent,
            fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun SetupStepDots(index: Int) {
    val label = stringResource(R.string.app_lock_step, index + 1)
    Row(
        Modifier.clearAndSetSemantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(17.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(3) { step -> PinLight(filled = step == index, setup = true, small = true) }
    }
}

@Composable
internal fun PinProgress(count: Int, failures: Int, setup: Boolean) {
    val colors = MaterialTheme.colorScheme
    val shake = remember { Animatable(0f) }
    LaunchedEffect(failures) {
        if (failures > 0) shake.animateTo(0f, keyframes {
            durationMillis = 260
            -9f at 45
            8f at 100
            -5f at 160
            3f at 215
        })
    }
    val progress = stringResource(R.string.app_lock_progress, count)
    Row(
        Modifier.graphicsLayer { translationX = shake.value.dp.toPx() }
            .clearAndSetSemantics {
                contentDescription = progress
                liveRegion = LiveRegionMode.Polite
            },
        horizontalArrangement = Arrangement.spacedBy(if (setup) 12.dp else 22.dp)
    ) {
        repeat(4) { index ->
            val filled = index < count
            val slot = if (setup) Modifier.size(42.dp)
                .background(if (filled) colors.primaryContainer else colors.surfaceContainerHigh, RoundedCornerShape(12.dp))
                .border(1.dp, colors.outlineVariant, RoundedCornerShape(12.dp)) else Modifier
            Box(slot, contentAlignment = Alignment.Center) {
                PinLight(filled, setup)
            }
        }
    }
}

@Composable
private fun PinLight(filled: Boolean, setup: Boolean, small: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val pinGradient = remember(colors) {
        Brush.linearGradient(listOf(lerp(colors.primary, colors.primaryContainer, .45f), colors.primary, colors.tertiary))
    }
    val fill by animateFloatAsState(if (filled) 1f else 0f, tween(140), label = "PIN digit")
    Box(
        Modifier.size(if (small) 14.dp else 18.dp)
            .drawBehind {
                if (fill > 0f) {
                    val halo = size.width * 1.35f
                    drawCircle(Brush.radialGradient(
                        listOf(colors.primary.copy(alpha = .45f), Color.Transparent), radius = halo
                    ), radius = halo, alpha = fill)
                }
            }
            .background(if (setup) colors.outlineVariant else Color.Transparent, CircleShape)
            .then(if (setup) Modifier else Modifier.border(1.75.dp, colors.outline, CircleShape))
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                alpha = fill
                scaleX = .55f + .45f * fill
                scaleY = scaleX
            }.background(pinGradient, CircleShape).border(1.dp, colors.primary, CircleShape)
        )
    }
}

@Composable
internal fun PinPad(
    enabled: Boolean,
    canErase: Boolean,
    compact: Boolean,
    onDigit: (Char) -> Unit,
    onErase: () -> Unit,
    onReveal: (() -> Unit)?
) {
    val palette = appLockPalette()
    val colors = palette.scheme
    val keyGlass = remember(palette) { Brush.linearGradient(palette.glass) }
    val rim = remember(palette) { Brush.linearGradient(palette.rim) }
    Column(
        Modifier.widthIn(max = 364.dp).fillMaxWidth().padding(horizontal = if (compact) 22.dp else 28.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 15.dp)
    ) {
        listOf("123", "456", "789", " 0<").forEach { keys ->
            Row(horizontalArrangement = Arrangement.spacedBy(if (compact) 13.dp else 19.dp),
                verticalAlignment = Alignment.CenterVertically) {
                keys.forEach { digit ->
                    val key = Modifier.weight(1f).heightIn(min = if (compact) 52.dp else 59.dp)
                    when (digit) {
                        ' ' -> if (onReveal != null) {
                            IconButton(onClick = onReveal, modifier = key, enabled = enabled) {
                                Icon(Icons.Outlined.Lightbulb, stringResource(R.string.app_lock_reveal),
                                    Modifier.size(28.dp), tint = colors.tertiary)
                            }
                        } else Spacer(key)
                        '<' -> IconButton(onClick = onErase, modifier = key, enabled = enabled && canErase) {
                            Icon(Icons.AutoMirrored.Outlined.Backspace, stringResource(R.string.app_lock_erase),
                                Modifier.size(28.dp), tint = if (enabled && canErase) colors.onSurface else colors.onSurfaceVariant)
                        }
                        else -> {
                            val interaction = remember { MutableInteractionSource() }
                            val pressed by interaction.collectIsPressedAsState()
                            val scale by animateFloatAsState(if (pressed) .93f else 1f, tween(95), label = "Key press")
                            Box(
                                key.graphicsLayer { scaleX = scale; scaleY = scale }
                                    .clip(CircleShape).background(keyGlass).border(1.dp, rim, CircleShape)
                                    .clickable(
                                        interactionSource = interaction, indication = ripple(color = colors.primary),
                                        role = Role.Button, enabled = enabled, onClick = { onDigit(digit) }
                                    ).padding(vertical = 5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(digit.toString(), fontSize = if (compact) 26.sp else 30.sp,
                                    lineHeight = if (compact) 32.sp else 36.sp, color = colors.onSurface)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HintInput(entry: PinEntry, busy: Boolean, enable: (String?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var text by remember { mutableStateOf("") }
    val valid = entry.acceptsHint(text)
    OutlinedTextField(
        value = text,
        onValueChange = { if (it.length <= 100) text = it },
        modifier = Modifier.widthIn(max = 388.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
        enabled = !busy, singleLine = true, shape = RoundedCornerShape(18.dp),
        leadingIcon = { Icon(Icons.Outlined.Lightbulb, null, tint = colors.primary) },
        label = { Text(stringResource(R.string.app_lock_hint)) },
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        isError = !valid,
        supportingText = { if (!valid) Text(stringResource(R.string.app_lock_unsafe)) }
    )
    LockPrimary(R.string.app_lock_enable, valid && !busy) { enable(text.trim().ifEmpty { null }) }
}

@Composable
internal fun HintAction(revealed: String?, onShow: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    if (revealed == null) {
        OutlinedButton(
            onClick = onShow,
            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 20.dp),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.surfaceContainerHigh),
            border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline)
        ) {
            Icon(Icons.Outlined.Lightbulb, null, Modifier.size(21.dp), tint = colors.tertiary)
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.app_lock_reveal), color = colors.onSurface, fontSize = 16.sp)
        }
    } else {
        Text(
            revealed,
            modifier = Modifier.padding(horizontal = 20.dp)
                .background(colors.surfaceContainerHigh, RoundedCornerShape(16.dp)).padding(14.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            color = colors.onSurface, textAlign = TextAlign.Center
        )
    }
}
