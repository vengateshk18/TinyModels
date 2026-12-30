package com.ai.tinymodels.feature.models.components

import android.text.format.Formatter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.feature.models.ModelImportProgress

/** The one dialog for bringing in a model file, from Home, Models and Settings alike. */
@Composable
internal fun ModelImportDialog(progress: ModelImportProgress, onCancel: () -> Unit) {
    val context = LocalContext.current
    val percent = progress.percent
    val detail = when {
        percent != null -> stringResource(
            R.string.library_import_progress, Formatter.formatShortFileSize(context, progress.bytesCopied), Formatter.formatShortFileSize(context, progress.totalBytes)
        )
        progress.bytesCopied > 0L -> Formatter.formatShortFileSize(context, progress.bytesCopied)
        else -> null
    }
    // A tap beside it must not stop a long copy; only the button does.
    Dialog({}, DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(
                Modifier.widthIn(max = 360.dp).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Tiny(TinyMood.READING, Modifier.size(if (LocalConfiguration.current.screenHeightDp < 480) 84.dp else 116.dp))
                Text(
                    progress.name?.let { stringResource(R.string.library_importing, it) } ?: stringResource(R.string.settings_importing_model),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, textAlign = TextAlign.Center
                )
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                val bar = Modifier.padding(vertical = 6.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                if (percent == null) LinearProgressIndicator(bar)
                else {
                    val part by animateFloatAsState(percent / 100f, tween(300), label = "import")
                    LinearProgressIndicator({ part }, bar, gapSize = 0.dp, drawStopIndicator = {})
                }
                Text(stringResource(R.string.settings_importing_model_keep_open), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                TextButton(onCancel) { Text(stringResource(R.string.common_cancel)) }
            }
        }
    }
}
