package com.ai.tinymodels.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R

/** What a downloaded model produces, so chat and image models are never confused. */
enum class ModelKind { TEXT, IMAGE }

@Composable
fun ModelKindChip(kind: ModelKind, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val image = kind == ModelKind.IMAGE
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (image) colors.tertiaryContainer else colors.secondaryContainer,
        contentColor = if (image) colors.onTertiaryContainer else colors.onSecondaryContainer,
        modifier = modifier,
    ) {
        Row(
            Modifier.padding(start = 6.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(if (image) Icons.Outlined.Image else Icons.Outlined.ChatBubbleOutline, null, Modifier.size(13.dp))
            Text(
                stringResource(if (image) R.string.model_kind_image else R.string.model_kind_text),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/** Heads the list of downloaded chat model files, matching the image models section. */
@Composable
fun DownloadedTextModelsHeader(modifier: Modifier = Modifier) {
    Row(
        modifier.padding(top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
        Column {
            Text(
                stringResource(R.string.downloaded_text_models),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(R.string.downloaded_text_models_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
