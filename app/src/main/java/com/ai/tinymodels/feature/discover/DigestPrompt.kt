package com.ai.tinymodels.feature.discover

import com.ai.tinymodels.core.common.DiscoverDigestNotifier
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.R
import com.ai.tinymodels.data.discover.DiscoverDigestHistory
import com.ai.tinymodels.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Offers tomorrow's papers once somebody has shown interest by opening one. Asked until answered, then never again. */
@HiltViewModel
internal class DigestPromptViewModel @Inject constructor(
    private val history: DiscoverDigestHistory,
    private val settings: SettingsRepository,
    @ApplicationContext private val context: Context
) : ViewModel() {
    val visible = combine(history.prompt, settings.dailyReminders) { prompt, reminders ->
        // On from the start, but nothing arrives before Android's permission is given.
        prompt == DigestPrompt.READY && (reminders.digest == null || !DiscoverDigestNotifier.channel.canPost(context))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun entryOpened() = viewModelScope.launch { history.entryOpened() }

    fun dismiss() = viewModelScope.launch { history.answerPrompt() }

    fun enable() = viewModelScope.launch {
        settings.setDiscoverDigestEnabled(true)
        history.answerPrompt()
    }
}

enum class DigestPrompt { NOT_YET, READY, ANSWERED }

@Composable
internal fun DigestPromptCard(onEnable: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Card(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = colors.secondaryContainer, contentColor = colors.onSecondaryContainer)) {
        Column(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Filled.NotificationsActive, null, Modifier.size(24.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.discover_prompt_title), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.discover_prompt_body), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.End, Alignment.CenterVertically) {
                TextButton(onDismiss) { Text(stringResource(R.string.discover_prompt_no)) }
                Button(onEnable, Modifier.padding(start = 8.dp)) { Text(stringResource(R.string.discover_prompt_yes)) }
            }
        }
    }
}
