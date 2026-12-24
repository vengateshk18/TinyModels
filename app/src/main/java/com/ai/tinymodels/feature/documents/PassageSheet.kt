package com.ai.tinymodels.feature.documents

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.ai.tinymodels.R
import com.ai.tinymodels.data.documents.PassageView
import com.ai.tinymodels.domain.documents.DocumentSource

/** The cited passage where it stands in the document, with the text before and after it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PassageSheet(title: String, target: DocumentSource.Target, onDismiss: () -> Unit, viewModel: DocumentsViewModel = hiltViewModel()) {
    val passages by produceState<List<PassageView>?>(null, target) { value = viewModel.passages(target) }
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceContainerLow, contentWindowInsets = { WindowInsets(0) }) {
        Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                LocalResources.current.documentPlace(target.place).takeIf(String::isNotEmpty)?.let {
                    Text(it, style = MaterialTheme.typography.labelLarge, color = colors.primary)
                }
            }
            val shown = passages
            when {
                shown == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(24.dp))
                shown.isEmpty() -> Text(stringResource(R.string.documents_passage_missing), color = colors.onSurfaceVariant)
                else -> SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        shown.forEach { passage ->
                            if (passage.position == target.position) Surface(color = colors.secondaryContainer,
                                contentColor = colors.onSecondaryContainer, shape = RoundedCornerShape(16.dp)) {
                                Text(passage.text, Modifier.fillMaxWidth().padding(16.dp), style = MaterialTheme.typography.bodyLarge)
                            } else Text(passage.text, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
