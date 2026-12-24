package com.ai.tinymodels.feature.onboarding

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.min

private data class ArtSpec(
    val icon: ImageVector,
    val badges: List<ImageVector>
)

private fun OnboardingArt.spec(): ArtSpec = when (this) {
    OnboardingArt.PRIVACY -> ArtSpec(Icons.Rounded.Lock, listOf(Icons.Rounded.WifiOff, Icons.Rounded.PhoneAndroid))
    OnboardingArt.ASK -> ArtSpec(Icons.AutoMirrored.Rounded.Chat, listOf(Icons.Rounded.Mic, Icons.Rounded.PhotoCamera))
    OnboardingArt.CREATE -> ArtSpec(Icons.Rounded.Brush, listOf(Icons.Rounded.AutoAwesome, Icons.Rounded.Image))
    OnboardingArt.PLAY -> ArtSpec(Icons.Rounded.SportsEsports, listOf(Icons.Rounded.Dns, Icons.AutoMirrored.Rounded.Article))
    OnboardingArt.START -> ArtSpec(Icons.Rounded.Palette, listOf(Icons.Rounded.Language, Icons.Rounded.Widgets))
}

/** The picture of one page. The two small signs move faster than the tile while the page is swiped. */
@Composable
internal fun OnboardingScene(art: OnboardingArt, swipe: () -> Float, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val spec = remember(art) { art.spec() }
    val accent = when (art) {
        OnboardingArt.PRIVACY, OnboardingArt.START -> colors.primary
        OnboardingArt.ASK, OnboardingArt.PLAY -> colors.secondary
        OnboardingArt.CREATE -> colors.tertiary
    }

    val drift by rememberInfiniteTransition(label = "artDrift").animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "artDriftValue"
    )

    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val side = min(maxWidth.value, maxHeight.value).dp
        if (side.value <= 0f) return@BoxWithConstraints

        Box(modifier = Modifier.size(side)) {
            // Soft glow under the tile.
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.26f), Color.Transparent),
                        center = center,
                        radius = size.minDimension * 0.52f
                    ),
                    radius = size.minDimension * 0.52f,
                    center = center
                )
            }

            // The tile itself.
            Box(
                modifier = Modifier
                    .fillMaxSize(0.82f)
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(34.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                accent.copy(alpha = 0.22f),
                                accent.copy(alpha = 0.07f)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        color = accent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(34.dp)
                    )
            ) {
                Box(
                    modifier = Modifier
                        .size(side * 0.34f)
                        .align(Alignment.Center)
                        .clip(CircleShape)
                        .background(colors.surface.copy(alpha = 0.94f))
                        .border(1.dp, accent.copy(alpha = 0.14f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = spec.icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(side * 0.16f)
                    )
                }
            }

            // Floating satellite chips.
            BadgeChip(
                icon = spec.badges[0],
                accent = accent,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .graphicsLayer { translationX = -swipe() * side.toPx() * .34f }
                    .offset {
                        IntOffset(
                            x = (side * 0.02f).roundToPx(),
                            y = (side * 0.10f + (drift * 5).dp).roundToPx()
                        )
                    },
                size = side * 0.20f
            )
            BadgeChip(
                icon = spec.badges[1],
                accent = accent,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .graphicsLayer { translationX = -swipe() * side.toPx() * .20f }
                    .offset {
                        IntOffset(
                            x = (side * 0.02f).roundToPx(),
                            y = (-(side * 0.10f) - (drift * 5).dp).roundToPx()
                        )
                    },
                size = side * 0.20f
            )
        }
    }
}

@Composable
private fun BadgeChip(
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, accent.copy(alpha = 0.18f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent.copy(alpha = 0.85f),
            modifier = Modifier.size(size * 0.46f)
        )
    }
}
