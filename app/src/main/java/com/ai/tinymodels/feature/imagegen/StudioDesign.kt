package com.ai.tinymodels.feature.imagegen

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.imagegen.ImageModelBadge
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.imagegen.ImageModelSpeed
import com.ai.tinymodels.domain.model.ImageModelFamily
import kotlinx.coroutines.delay

/** Shrinks slightly while pressed and springs back, so taps feel physical. */
@Composable
internal fun Modifier.studioPressScale(interaction: MutableInteractionSource, pressed: Float = .97f): Modifier {
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (isPressed) pressed else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "Press scale",
    )
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * Fades and lifts content into place once. [order] staggers siblings; pass [enabled] false to
 * show content immediately (for example, an item that already appeared before a scroll).
 */
@Composable
internal fun Modifier.studioEntrance(order: Int = 0, enabled: Boolean = true, lift: Dp = 18.dp): Modifier {
    val progress = remember { Animatable(if (enabled) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            delay(order.coerceIn(0, 8) * 45L)
            progress.animateTo(1f, spring(dampingRatio = .82f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    val distance = with(LocalDensity.current) { lift.toPx() }
    return graphicsLayer {
        val value = progress.value
        alpha = value.coerceIn(0f, 1f)
        translationY = (1f - value) * distance
    }
}

/** The image screens' top bar: no divider, same colour as the page, and the title cross-fades. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StudioTopBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    TopAppBar(
        title = {
            AnimatedContent(
                targetState = title,
                transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(120)) },
                label = "Top bar title",
            ) { text ->
                Text(text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surfaceContainerLow),
    )
}

/** The primary action: a slow colour sweep while it can run, flat while it can't. */
@Composable
internal fun StudioCreateButton(
    text: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val sweep = rememberInfiniteTransition(label = "Create sweep")
    val shift by sweep.animateFloat(
        0f, 1f, infiniteRepeatable(tween(3_600, easing = LinearEasing), RepeatMode.Reverse), label = "Create shift",
    )
    val shape = RoundedCornerShape(20.dp)
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        color = Color.Transparent,
        contentColor = if (enabled) colors.onPrimary else colors.onSurface.copy(alpha = .38f),
        interactionSource = interaction,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp).studioPressScale(interaction),
    ) {
        Box(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape).background(
                if (enabled) Brush.linearGradient(
                    listOf(colors.primary, colors.tertiary, colors.primary),
                    start = Offset(-600f + 1_200f * shift, 0f),
                    end = Offset(600f + 1_200f * shift, 240f),
                ) else Brush.linearGradient(listOf(colors.onSurface.copy(alpha = .12f), colors.onSurface.copy(alpha = .12f))),
            ),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(icon, null, Modifier.size(22.dp))
                Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** A gradient tile whose icon hints at what the model is for. */
@Composable
internal fun StudioModelGlyph(model: ImageModelManifest, size: Dp = 48.dp, muted: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val icon = when (model.family) {
        ImageModelFamily.SDXS -> Icons.Outlined.Bolt
        ImageModelFamily.SD15_TINY -> Icons.Outlined.PhoneAndroid
        ImageModelFamily.SD15 -> Icons.Outlined.Palette
        else -> Icons.Outlined.AutoAwesome
    }
    val brush = if (muted) Brush.linearGradient(listOf(colors.surfaceContainerHighest, colors.surfaceContainerHigh))
    else Brush.linearGradient(listOf(colors.primaryContainer, colors.tertiaryContainer))
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * .3f)).background(brush),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, null, Modifier.size(size * .5f),
            tint = if (muted) colors.onSurfaceVariant else colors.onPrimaryContainer,
        )
    }
}

@Composable
internal fun StudioBadgeChip(badge: ImageModelBadge) {
    val colors = MaterialTheme.colorScheme
    val (icon, container, content) = when (badge) {
        ImageModelBadge.BEST_FOR_DEVICE -> Triple(Icons.Outlined.Verified, colors.primary, colors.onPrimary)
        ImageModelBadge.FASTEST -> Triple(Icons.Outlined.Bolt, colors.tertiaryContainer, colors.onTertiaryContainer)
        ImageModelBadge.BEST_QUALITY -> Triple(Icons.Outlined.Star, colors.secondaryContainer, colors.onSecondaryContainer)
        ImageModelBadge.LIGHTEST -> Triple(Icons.Outlined.Download, colors.secondaryContainer, colors.onSecondaryContainer)
    }
    Surface(shape = RoundedCornerShape(50), color = container, contentColor = content) {
        Row(
            Modifier.padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, null, Modifier.size(14.dp))
            Text(stringResource(badgeLabel(badge)), style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

/** A quiet fact about a model: its size, memory need, speed or steps. */
@Composable
internal fun StudioPill(icon: ImageVector, text: String, emphasis: Boolean = false, warning: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val content = when {
        warning -> colors.error
        emphasis -> colors.primary
        else -> colors.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (warning) colors.errorContainer.copy(alpha = .45f) else colors.surfaceContainerHighest.copy(alpha = .7f),
        contentColor = content,
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(icon, null, Modifier.size(14.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@StringRes
internal fun badgeLabel(badge: ImageModelBadge): Int = when (badge) {
    ImageModelBadge.BEST_FOR_DEVICE -> R.string.image_badge_best
    ImageModelBadge.FASTEST -> R.string.image_badge_fastest
    ImageModelBadge.BEST_QUALITY -> R.string.image_badge_quality
    ImageModelBadge.LIGHTEST -> R.string.image_badge_lightest
}

@StringRes
internal fun speedLabel(speed: ImageModelSpeed): Int = when (speed) {
    ImageModelSpeed.FASTEST -> R.string.image_speed_fastest
    ImageModelSpeed.FAST -> R.string.image_speed_fast
    ImageModelSpeed.MODERATE -> R.string.image_speed_moderate
    ImageModelSpeed.SLOW -> R.string.image_speed_slow
}

@StringRes
internal fun styleLabel(style: StudioStyle): Int = when (style) {
    StudioStyle.NONE -> R.string.image_style_none
    StudioStyle.PHOTO -> R.string.image_style_photo
    StudioStyle.CINEMATIC -> R.string.image_style_cinematic
    StudioStyle.ANIME -> R.string.image_style_anime
    StudioStyle.DIGITAL_ART -> R.string.image_style_digital
    StudioStyle.WATERCOLOR -> R.string.image_style_watercolor
    StudioStyle.RENDER_3D -> R.string.image_style_3d
}

@StringRes
internal fun qualityLabel(quality: StudioQuality): Int = when (quality) {
    StudioQuality.FAST -> R.string.image_quality_fast
    StudioQuality.BALANCED -> R.string.image_quality_balanced
    StudioQuality.DETAILED -> R.string.image_quality_detailed
}

@Composable
internal fun stepsLabel(model: ImageModelManifest): String =
    if (model.minSteps == model.maxSteps) stringResource(R.string.image_model_steps, model.minSteps)
    else stringResource(R.string.image_model_steps_range, model.minSteps, model.maxSteps)
