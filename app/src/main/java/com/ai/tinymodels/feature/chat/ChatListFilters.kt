package com.ai.tinymodels.feature.chat

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.feed.FeedOptionsGroup
import com.ai.tinymodels.core.ui.feed.FeedOptionsSheet

internal val ChatListOptionsSaver = listSaver<ChatListOptions, Any?>(
    save = { listOf(it.sort.name, it.pinnedOnly, it.period.name, it.model) },
    restore = { ChatListOptions(ChatSort.valueOf(it[0] as String), it[1] as Boolean, ChatPeriod.valueOf(it[2] as String), it[3] as String?) },
)

@get:StringRes
internal val ChatSort.label: Int
    get() = when (this) {
        ChatSort.RECENT -> R.string.chat_sort_recent
        ChatSort.OLDEST -> R.string.chat_sort_oldest
        ChatSort.TITLE -> R.string.chat_sort_title
        ChatSort.LONGEST -> R.string.chat_sort_longest
    }

@get:StringRes
internal val ChatPeriod.label: Int
    get() = when (this) {
        ChatPeriod.ANY -> R.string.chat_filter_any_time
        ChatPeriod.TODAY -> R.string.chat_filter_today
        ChatPeriod.WEEK -> R.string.chat_filter_week
        ChatPeriod.MONTH -> R.string.chat_filter_month
    }

@Composable
internal fun ChatFilterSheet(current: ChatListOptions, models: List<String>, onDismiss: () -> Unit, onApply: (ChatListOptions) -> Unit) {
    var draft by remember(current) { mutableStateOf(current) }
    FeedOptionsSheet(stringResource(R.string.feed_filter), onDismiss, onReset = { draft = draft.withoutFilters() }, onApply = { onApply(draft) }) {
        Choices(R.string.chat_filter_show) {
            Choice(stringResource(R.string.chat_filter_all), !draft.pinnedOnly) { draft = draft.copy(pinnedOnly = false) }
            Choice(stringResource(R.string.chat_section_pinned), draft.pinnedOnly) { draft = draft.copy(pinnedOnly = true) }
        }
        Choices(R.string.chat_filter_when) {
            ChatPeriod.entries.forEach { period -> Choice(stringResource(period.label), draft.period == period) { draft = draft.copy(period = period) } }
        }
        // A chosen model whose chats were just deleted stays listed, so it can be switched off.
        val names = models + listOfNotNull(draft.model?.takeIf { it !in models })
        if (names.isNotEmpty()) Choices(R.string.chat_filter_model) {
            Choice(stringResource(R.string.chat_filter_any_model), draft.model == null) { draft = draft.copy(model = null) }
            names.forEach { name -> Choice(name, draft.model == name) { draft = draft.copy(model = name) } }
        }
    }
}

@Composable
internal fun ChatSortSheet(current: ChatSort, onDismiss: () -> Unit, onApply: (ChatSort) -> Unit) {
    var draft by remember(current) { mutableStateOf(current) }
    FeedOptionsSheet(stringResource(R.string.feed_sort), onDismiss, onReset = { draft = ChatSort.RECENT }, onApply = { onApply(draft) }) {
        Column(Modifier.selectableGroup()) {
            ChatSort.entries.forEach { sort ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(draft == sort, role = Role.RadioButton) { draft = sort },
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(draft == sort, onClick = null)
                    Text(stringResource(sort.label))
                }
            }
        }
    }
}

/** What is being filtered, above the list. Tapping one removes it. */
@Composable
internal fun ChatFilterChips(options: ChatListOptions, onChange: (ChatListOptions) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
        if (options.pinnedOnly) ActiveFilter(stringResource(R.string.chat_section_pinned)) { onChange(options.copy(pinnedOnly = false)) }
        if (options.period != ChatPeriod.ANY) ActiveFilter(stringResource(options.period.label)) { onChange(options.copy(period = ChatPeriod.ANY)) }
        options.model?.let { ActiveFilter(it) { onChange(options.copy(model = null)) } }
    }
}

@Composable
private fun ActiveFilter(label: String, onRemove: () -> Unit) {
    val remove = stringResource(R.string.chat_filter_remove, label)
    InputChip(true, onRemove, label = { Text(label, maxLines = 1) }, trailingIcon = { Icon(Icons.Filled.Close, null, Modifier.size(16.dp)) },
        modifier = Modifier.semantics { contentDescription = remove })
}

@Composable
private fun Choices(@StringRes title: Int, content: @Composable () -> Unit) = FeedOptionsGroup(stringResource(title)) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) =
    FilterChip(selected, onClick, label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) })
