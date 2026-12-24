package com.ai.tinymodels.feature.home

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.tiny.TINY_PEEK_EDGE
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.core.ui.tiny.TinyStance
import com.ai.tinymodels.feature.imagegen.studioModelDisplayName

/** Opens Image Studio. Tiny paints beside the words, in the colours of the theme. */
@Composable
internal fun CreateImageCard(showTiny: Boolean, tinyAtStart: Boolean, onClick: () -> Unit) {
    val mirrored = showTiny && tinyAtStart != (LocalLayoutDirection.current == LayoutDirection.Rtl)
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp), color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer
    ) {
        Box(Modifier.heightIn(min = if (showTiny) 136.dp else 96.dp)) {
            // The hills rise where Tiny stands.
            Canvas(Modifier.matchParentSize().scale(if (mirrored) -1f else 1f, 1f)) {
                fun hill(start: Float, top: Float, end: Float) = Path().apply {
                    moveTo(size.width * start, size.height)
                    cubicTo(size.width * (start + .16f), size.height * .62f, size.width * .72f, size.height * (top + .22f), size.width * .84f, size.height * top)
                    quadraticTo(size.width * .93f, size.height * (top - .12f), size.width, size.height * end)
                    lineTo(size.width, size.height); close()
                }
                drawPath(hill(.40f, .46f, .30f), colors.secondary.copy(alpha = .22f))
                drawPath(hill(.56f, .72f, .58f), colors.tertiary.copy(alpha = .28f))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                val painter = @Composable { StageTiny("image", TinyMood.PAINTING, Modifier.padding(horizontal = 10.dp).padding(top = 6.dp).size(124.dp), TinyStance.ON_EDGE) }
                if (showTiny && tinyAtStart) painter()
                Column(Modifier.weight(1f).align(Alignment.CenterVertically).padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.image_entry_studio), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.home_create_image_body), style = MaterialTheme.typography.bodySmall)
                }
                if (showTiny && !tinyAtStart) painter()
                if (!showTiny) Icon(Icons.Filled.AutoAwesome, null, Modifier.align(Alignment.CenterVertically).padding(end = 18.dp).size(28.dp))
            }
        }
    }
}

/**
 * Tiny looks over the upper edge of [card] and holds on to it. It gets its own room above the card and
 * only its fingers touch it. [beside] can use the room next to it. Without a card there is no Tiny either.
 */
@Composable
internal fun PeekOver(id: String, mood: TinyMood, atStart: Boolean, size: Dp = 80.dp, beside: @Composable () -> Unit = {}, card: @Composable () -> Unit) = Layout(content = {
    Box { card() }
    StageTiny(id, mood, Modifier.size(size), TinyStance.PEEK)
    Box { beside() }
}) { (cardPart, tinyPart, besidePart), constraints ->
    val placed = cardPart.measure(constraints)
    val tiny = tinyPart.measure(constraints.copy(minWidth = 0, minHeight = 0))
    if (placed.height == 0) layout(placed.width, 0) {}
    else {
        val margin = 36.dp.roundToPx()
        val text = besidePart.measure(Constraints(maxWidth = (placed.width - tiny.width - 2 * margin).coerceAtLeast(0)))
        val space = 12.dp.roundToPx()
        // The antenna may use the gap between two cards, nothing more. Tall text gets the room it needs.
        val edge = maxOf((tiny.height * TINY_PEEK_EDGE).toInt() - space, if (text.height > 0) text.height + space else 0)
        layout(placed.width, placed.height + edge) {
            placed.placeRelative(0, edge)
            tiny.placeRelative(if (atStart) margin else placed.width - tiny.width - margin, edge - (tiny.height * TINY_PEEK_EDGE).toInt())
            text.placeRelative(if (atStart) placed.width - text.width else 0, edge - space - text.height)
        }
    }
}

/** One model in "Your models": what it is and the one thing to do with it. */
@Composable
internal fun ModelRow(id: String, name: String, detail: String, @StringRes action: Int, download: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(action)
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = label, onClick = onClick).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.clearAndSetSemantics {}) { ModelAvatarBadge(id, size = 40.dp, displayName = name) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Surface(shape = CircleShape, color = if (download) colors.secondaryContainer else colors.surfaceContainerHighest, contentColor = if (download) colors.onSecondaryContainer else colors.onSurface) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp).clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (download) Icon(Icons.Filled.Download, null, Modifier.size(15.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Image models that are here, then the one this phone should get. */
@Composable
internal fun ImageModelRows(onUse: (String) -> Unit, onOpen: (String) -> Unit, viewModel: HomeImageViewModel = hiltViewModel()) {
    val known by viewModel.models.collectAsStateWithLifecycle()
    val resources = LocalContext.current.resources
    val models = known
    if (models == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 20.dp))
        return
    }
    val here = models.options.filter { it.installed }
    val pick = models.recommended?.takeUnless { it.installed }
    if (here.isEmpty()) Text(
        stringResource(if (pick == null) R.string.home_image_not_supported else R.string.home_no_image_models), Modifier.padding(vertical = 8.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    for (option in here.takeLast(3) + listOfNotNull(pick)) {
        val size = Formatters.formatBytes(option.sizeBytes, resources)
        ModelRow(
            option.manifest.id, studioModelDisplayName(option.manifest),
            stringResource(R.string.home_level_size, size, stringResource(if (option.installed) option.tier.labelRes else R.string.image_badge_best)),
            if (option.installed) R.string.common_open else R.string.home_get_model, download = !option.installed
        ) { if (option.installed) onUse(option.manifest.id) else onOpen(option.manifest.id) }
    }
}
