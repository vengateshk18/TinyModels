package com.ai.tinymodels.feature.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.components.TinyModelsLogo
import com.ai.tinymodels.core.ui.withTabularFigures
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val capabilityLevels = listOf(AiCapability.LOW, AiCapability.LIMITED, AiCapability.GOOD, AiCapability.EXCELLENT)
private const val BYTES_PER_MIB = 1024L * 1024L

@Composable
internal fun CapabilityCard(device: DeviceInfoState, freeStorageBytes: Long) {
    val colors = MaterialTheme.colorScheme
    val ink = colors.onPrimaryContainer
    val panel = Brush.linearGradient(
        listOf(colors.primaryContainer, lerp(colors.primaryContainer, colors.secondaryContainer, 0.36f))
    )

    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = colors.primaryContainer, contentColor = ink),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.fillMaxWidth().background(panel).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(stringResource(R.string.home_device_card_title), style = MaterialTheme.typography.labelLarge)
                    Text(
                        stringResource(device.aiCapabilityLevel.labelRes),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                CapabilityEmblem()
            }

            val active = capabilityLevels.indexOf(device.aiCapabilityLevel)
            // The rating above already announces the current level.
            Row(
                Modifier.clearAndSetSemantics {},
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                capabilityLevels.forEachIndexed { index, level ->
                    val current = index == active
                    val fill = when {
                        current -> ink
                        index < active -> ink.copy(alpha = 0.52f)
                        else -> ink.copy(alpha = 0.17f)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.fillMaxWidth().height(5.dp).background(fill, RoundedCornerShape(5.dp)))
                        Text(
                            stringResource(level.labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (current) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            HorizontalDivider(color = ink.copy(alpha = 0.14f))
            Row(
                modifier = Modifier.height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DeviceMetric(
                    Icons.Filled.Memory,
                    stringResource(R.string.home_setup_available_ram),
                    freeBytes = device.availableRamForAiMb * BYTES_PER_MIB,
                    totalBytes = device.totalRamMb * BYTES_PER_MIB,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                DeviceMetric(
                    Icons.Filled.Storage,
                    stringResource(R.string.home_setup_free_storage),
                    freeBytes = freeStorageBytes,
                    totalBytes = (device.freeStorageMb + device.usedStorageMb) * BYTES_PER_MIB,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun DeviceMetric(icon: ImageVector, label: String, freeBytes: Long, totalBytes: Long, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val resources = LocalContext.current.resources
    Column(
        modifier.background(colors.surface.copy(alpha = 0.45f), RoundedCornerShape(13.dp)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
        Text(
            stringResource(
                R.string.device_ram_usage_free_of,
                Formatters.formatBytes(freeBytes, resources),
                Formatters.formatBytes(totalBytes, resources)
            ),
            style = MaterialTheme.typography.bodyMedium.withTabularFigures(),
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun CapabilityEmblem() {
    val phase = rememberInfiniteTransition(label = "capability orbit").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 8_000, easing = LinearEasing)),
        label = "capability orbit phase"
    )
    val colors = MaterialTheme.colorScheme
    val orbitInk = colors.onPrimaryContainer

    Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val emblemCenter = Offset(size.width / 2f, size.height / 2f)
                val halo = Brush.radialGradient(
                    listOf(lerp(colors.primary, colors.tertiary, 0.24f), Color.Transparent),
                    center = emblemCenter,
                    radius = size.minDimension * 0.49f
                )
                val orbitSize = Size(size.width * 0.89f, size.height * 0.46f)
                val topLeft = emblemCenter - Offset(orbitSize.width / 2f, orbitSize.height / 2f)
                val stroke = Stroke(1.dp.toPx())

                onDrawBehind {
                    val progress = phase.value
                    drawCircle(halo, radius = size.minDimension * 0.49f, alpha = 0.27f + 0.23f * capabilityPulse(progress))
                    repeat(2) { index ->
                        val tilt = if (index == 0) -29f else 29f
                        val angle = (if (index == 0) progress else 0.4f - progress) * 2.0 * PI
                        val satellite = emblemCenter + Offset(
                            cos(angle).toFloat() * orbitSize.width / 2f,
                            sin(angle).toFloat() * orbitSize.height / 2f
                        )
                        rotate(tilt, pivot = emblemCenter) {
                            drawOval(orbitInk.copy(alpha = 0.30f), topLeft, orbitSize, style = stroke)
                            drawCircle(
                                color = if (index == 0) colors.primary else colors.tertiary,
                                radius = if (index == 0) 3.dp.toPx() else 2.dp.toPx(),
                                center = satellite
                            )
                        }
                    }
                }
            }
        )
        TinyModelsLogo(
            size = 46.dp,
            useThemeColors = true,
            modifier = Modifier.graphicsLayer {
                val pulse = capabilityPulse(phase.value)
                rotationZ = -10f + pulse * 6f
                scaleX = 1f + pulse * 0.06f
                scaleY = scaleX
            }
        )
    }
}
