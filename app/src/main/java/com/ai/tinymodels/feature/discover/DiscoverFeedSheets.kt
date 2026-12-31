package com.ai.tinymodels.feature.discover

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.feed.FeedOptionsGroup
import com.ai.tinymodels.core.ui.feed.FeedOptionsSheet
import com.ai.tinymodels.data.discover.PaperEdition
import java.time.LocalDate
import java.time.ZoneOffset

/** Which options sheet the Discover app bar opened. */
internal enum class DiscoverSheet { FILTER, SORT }

internal val PaperFilter.label: Int
    get() = when (this) {
        PaperFilter.ALL -> R.string.discover_all
        PaperFilter.ON_DEVICE -> R.string.discover_on_device
        PaperFilter.WITH_CODE -> R.string.discover_with_code
        PaperFilter.SAVED -> R.string.reader_saved
    }

internal val BlogCategory.label: Int
    get() = when (this) {
        BlogCategory.ALL -> R.string.discover_all_posts
        BlogCategory.COMMUNITY -> R.string.discover_community
        BlogCategory.CHANGELOG -> R.string.discover_changelog
    }

/** Edition and shown papers; both stay a draft until Apply. */
@Composable
internal fun PaperFilterSheet(
    edition: PaperEdition,
    filter: PaperFilter,
    onDismiss: () -> Unit,
    onApply: (PaperFilterDraft) -> Unit,
) {
    var editionKey by rememberSaveable { mutableStateOf(edition.key) }
    var shown by rememberSaveable { mutableStateOf(filter) }
    val draftEdition = PaperEdition.restore(editionKey)
    FeedOptionsSheet(
        title = stringResource(R.string.feed_filter),
        onDismiss = onDismiss,
        onReset = {
            val defaults = PaperFilterDraft()
            editionKey = defaults.edition.key
            shown = defaults.filter
        },
        onApply = { onApply(PaperFilterDraft(draftEdition, shown)) },
    ) {
        FeedOptionsGroup(stringResource(R.string.discover_edition)) {
            PaperEditionChips(draftEdition) { editionKey = it.key }
        }
        FeedOptionsGroup(stringResource(R.string.discover_show)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperFilter.entries.forEach { option ->
                    SheetChip(shown == option, stringResource(option.label)) { shown = option }
                }
            }
        }
    }
}

/** Category and tag of blog posts; both stay a draft until Apply. */
@Composable
internal fun BlogFilterSheet(
    category: BlogCategory,
    tag: String,
    tags: List<String>,
    onDismiss: () -> Unit,
    onApply: (BlogFilterDraft) -> Unit,
) {
    var draftCategory by rememberSaveable { mutableStateOf(category) }
    var draftTag by rememberSaveable { mutableStateOf(tag) }
    FeedOptionsSheet(
        title = stringResource(R.string.feed_filter),
        onDismiss = onDismiss,
        onReset = {
            val defaults = BlogFilterDraft()
            draftCategory = defaults.category
            draftTag = defaults.tag
        },
        onApply = { onApply(BlogFilterDraft(draftCategory, draftTag)) },
    ) {
        FeedOptionsGroup(stringResource(R.string.discover_category)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BlogCategory.entries.forEach { option ->
                    SheetChip(draftCategory == option, stringResource(option.label)) { draftCategory = option }
                }
            }
        }
        if (tags.isNotEmpty()) {
            FeedOptionsGroup(stringResource(R.string.discover_tag)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SheetChip(draftTag.isBlank(), stringResource(R.string.discover_all_tags)) { draftTag = "" }
                    tags.forEach { option ->
                        SheetChip(draftTag == option, option) { draftTag = option }
                    }
                }
            }
        }
    }
}

/** The paper order; the default reads as Featured, Source order or Relevance. */
@Composable
internal fun PaperSortSheet(
    sort: PaperSort,
    query: String,
    sourceOrder: Boolean,
    onDismiss: () -> Unit,
    onApply: (PaperSort) -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf(sort) }
    FeedOptionsSheet(
        title = stringResource(R.string.feed_sort),
        onDismiss = onDismiss,
        onReset = { draft = PaperSort.DEFAULT },
        onApply = { onApply(draft) },
    ) {
        SortOptions(PaperSort.entries, draft, { stringResource(paperSortLabel(it, query, sourceOrder)) }) { draft = it }
    }
}

/** Newest or oldest blog posts first. */
@Composable
internal fun BlogSortSheet(oldestFirst: Boolean, onDismiss: () -> Unit, onApply: (Boolean) -> Unit) {
    var draft by rememberSaveable { mutableStateOf(oldestFirst) }
    FeedOptionsSheet(
        title = stringResource(R.string.feed_sort),
        onDismiss = onDismiss,
        onReset = { draft = false },
        onApply = { onApply(draft) },
    ) {
        SortOptions(listOf(false, true), draft, {
            stringResource(if (it) R.string.discover_oldest else R.string.discover_newest)
        }) { draft = it }
    }
}

@Composable
private fun <T> SortOptions(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    Column(Modifier.fillMaxWidth().selectableGroup()) {
        options.forEach { option ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .selectable(selected = option == selected, role = Role.RadioButton, onClick = { onSelect(option) })
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(selected = option == selected, onClick = null)
                Text(label(option), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** The current tab's non-default options as removable chips, with Clear filters when there are several. */
@Composable
internal fun ActiveFilterRow(
    chips: List<DiscoverChip>,
    onClear: (DiscoverChip) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(PaddingValues(horizontal = 16.dp)),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        chips.forEach { chip ->
            val label = chipLabel(chip)
            val remove = stringResource(R.string.discover_filter_remove, label)
            InputChip(
                selected = true,
                onClick = { onClear(chip) },
                label = { Text(label, maxLines = 1) },
                trailingIcon = { Icon(Icons.Filled.Close, null, Modifier.size(InputChipDefaults.IconSize)) },
                modifier = Modifier.semantics { contentDescription = remove },
            )
        }
        if (chips.size > 1) {
            TextButton(onClick = onClearAll) { Text(stringResource(R.string.discover_filters_clear)) }
        }
    }
}

@Composable
private fun chipLabel(chip: DiscoverChip): String = when (chip) {
    is DiscoverChip.Edition -> editionLabel(chip.edition)
    is DiscoverChip.Show -> stringResource(chip.filter.label)
    is DiscoverChip.PaperOrder -> stringResource(paperSortLabel(chip.sort, query = "", sourceOrder = false))
    is DiscoverChip.Category -> stringResource(chip.category.label)
    is DiscoverChip.Tag -> chip.tag
    DiscoverChip.Oldest -> stringResource(R.string.discover_oldest)
}

@Composable
private fun editionLabel(edition: PaperEdition): String {
    val today = LocalDate.now(ZoneOffset.UTC)
    return when (editionChoice(edition, today)) {
        EditionChoice.LATEST -> stringResource(R.string.discover_latest)
        EditionChoice.TRENDING -> stringResource(R.string.discover_trending)
        EditionChoice.TODAY -> stringResource(R.string.discover_today)
        EditionChoice.YESTERDAY -> stringResource(R.string.discover_yesterday)
        EditionChoice.PICKED -> publicationDate(edition.key, LocalResources.current.configuration.locales[0])
            ?: edition.key
    }
}
