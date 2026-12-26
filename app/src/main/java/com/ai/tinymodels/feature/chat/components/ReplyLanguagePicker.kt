package com.ai.tinymodels.feature.chat.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.core.ui.tiny.TinyMood
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.components.bottomSheetTopSafePadding
import com.ai.tinymodels.domain.voice.ReplyLanguage

/** The chosen language in its own words, or "Same as my question". */
@Composable
internal fun replyLanguageName(tag: String): String =
    ReplyLanguage.of(tag)?.ownName ?: stringResource(R.string.reply_language_auto)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReplyLanguageSheet(
    selected: String, onSelect: (String) -> Unit, onDismiss: () -> Unit, forSpeechInput: Boolean = false
) {
    var query by rememberSaveable { mutableStateOf("") }
    val languages = ReplyLanguage.search(query, LocalConfiguration.current.locales[0])
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow, contentWindowInsets = { WindowInsets(0) },
        modifier = Modifier.bottomSheetTopSafePadding()
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding()) {
            Text(stringResource(if (forSpeechInput) R.string.voice_input_language else R.string.reply_language_title),
                Modifier.padding(horizontal = 20.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (!forSpeechInput) Text(
                stringResource(R.string.reply_language_body), Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                label = { Text(stringResource(R.string.voice_language_search)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
            )
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(bottom = 24.dp)) {
                if (query.isBlank()) item("auto") {
                    LanguageRow(stringResource(if (forSpeechInput) R.string.voice_input_device_language else R.string.reply_language_auto),
                        null, ReplyLanguage.of(selected) == null) { onSelect("") }
                }
                if (languages.isEmpty()) item("empty") {
                    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Tiny(TinyMood.CONFUSED, Modifier.size(84.dp))
                        Text(stringResource(R.string.voice_language_empty))
                        TextButton(onClick = { query = "" }) { Text(stringResource(R.string.voice_language_clear)) }
                    }
                }
                items(languages, key = { it.tag }) { language ->
                    LanguageRow(language.ownName, language.englishName.takeIf { it != language.ownName }, language.tag == selected) {
                        onSelect(language.tag)
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageRow(name: String, english: String?, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(selected, role = Role.RadioButton, onClick = onClick)
        .padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        RadioButton(selected, null)
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (english != null) Text(english, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
