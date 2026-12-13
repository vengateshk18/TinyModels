package com.ai.tinymodels.feature.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.navigation.SettingsGear
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Round tonal settings button for every tab's top bar. It settles in with a quarter turn when the
 * screen appears, squashes while pressed, and spins half a turn with a primary-colored flash before
 * Settings opens, so the tap feels answered before the screen changes.
 */
@Composable
internal fun SettingsGearButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val rotation = remember { Animatable(-90f) }
    var opening by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(
        if (pressed) .86f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "Gear press"
    )
    val tint by animateColorAsState(if (opening || pressed) colors.primary else colors.onSurfaceVariant,
        tween(180), label = "Gear tint")
    val fill by animateColorAsState(if (opening || pressed) colors.primaryContainer else colors.surfaceContainerHighest,
        tween(180), label = "Gear fill")

    LaunchedEffect(Unit) {
        rotation.animateTo(0f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow))
    }
    // Reset when the screen comes back from Settings.
    LaunchedEffect(opening) {
        if (opening) {
            delay(600)
            opening = false
        }
    }

    Surface(
        onClick = {
            if (opening) return@Surface
            opening = true
            scope.launch {
                rotation.animateTo(
                    SettingsGear.nextRotation(rotation.targetValue),
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
                )
            }
            scope.launch {
                // Long enough for the spin to read, short enough not to feel slow.
                delay(150)
                onClick()
            }
        },
        modifier = modifier.padding(start = 10.dp, end = 8.dp).size(40.dp).graphicsLayer { scaleX = press; scaleY = press },
        shape = CircleShape,
        color = fill,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .6f)),
        interactionSource = interaction
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                Icons.Outlined.Settings,
                contentDescription = stringResource(R.string.settings_title),
                tint = tint,
                modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = rotation.value }
            )
        }
    }
}
