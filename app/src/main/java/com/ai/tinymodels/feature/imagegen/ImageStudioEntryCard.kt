package com.ai.tinymodels.feature.imagegen

import androidx.annotation.StringRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R

@Composable
internal fun ImageStudioEntryCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @StringRes titleRes: Int = R.string.image_entry_studio
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val motion = rememberInfiniteTransition(label = "Studio entry")
    // Read only in draw and graphics layers, so the card never recomposes per frame.
    val drift by motion.animateFloat(
        0f, 1f, infiniteRepeatable(tween(7_000, easing = LinearEasing), RepeatMode.Reverse), label = "Entry drift",
    )
    val breath by motion.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1_800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "Entry sparkle",
    )
    val container = colors.tertiaryContainer
    val glow = colors.primaryContainer
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().studioPressScale(interaction),
        shape = RoundedCornerShape(22.dp),
        color = container,
        contentColor = colors.onTertiaryContainer,
        interactionSource = interaction,
    ) {
        Row(
            Modifier
                .drawBehind {
                    drawRect(
                        Brush.linearGradient(
                            listOf(container, glow, container),
                            start = Offset(size.width * (drift - .6f), 0f),
                            end = Offset(size.width * (drift + .6f), size.height),
                        ),
                    )
                }
                .padding(horizontal = 15.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.tertiary,
                contentColor = colors.onTertiary
            ) {
                Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp).graphicsLayer {
                            val scale = .92f + breath * .14f
                            scaleX = scale
                            scaleY = scale
                            rotationZ = (breath - .5f) * 14f
                        },
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(stringResource(titleRes), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.image_entry_subtitle), style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}
