package com.ai.tinymodels.core.ui.feed

import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R

/**
 * A feed's app bar. The search icon turns the title into a focused search field; back
 * (or the system back gesture) closes it again. [actions] show only while not searching.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedTopBar(
    title: String,
    searching: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    searchPlaceholder: String,
    modifier: Modifier = Modifier,
    onSubmit: (() -> Unit)? = null,
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
    /** Stands next to the title, on screens too low for a row of its own. */
    beside: (@Composable () -> Unit)? = null,
    /** Shown while not searching, on pages that are not a tab. */
    navigation: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    BackHandler(enabled = searching, onBack = onCloseSearch)
    val keyboard = LocalSoftwareKeyboardController.current
    TopAppBar(
        modifier = modifier,
        colors = colors,
        navigationIcon = {
            if (searching) {
                IconButton(onClick = onCloseSearch) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.feed_search_close))
                }
            } else navigation()
        },
        title = {
            AnimatedContent(
                targetState = searching,
                transitionSpec = {
                    (fadeIn() + slideInHorizontally { it / 6 }) togetherWith (fadeOut() + slideOutHorizontally { -it / 6 })
                },
                label = "feedTitle",
            ) { open ->
                if (!open) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(title, fontWeight = FontWeight.SemiBold)
                        beside?.invoke()
                    }
                } else {
                    val focus = remember { FocusRequester() }
                    // Focus a fresh search only. Returning from a detail page with a
                    // query still open must not pop the keyboard back up.
                    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
                    TextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        placeholder = { Text(searchPlaceholder) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            keyboard?.hide()
                            onSubmit?.invoke()
                        }),
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { onQueryChange("") }) {
                                    Icon(Icons.Filled.Close, stringResource(R.string.feed_search_clear))
                                }
                            }
                        },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
            }
        },
        actions = {
            if (!searching) {
                IconButton(onClick = onOpenSearch) {
                    Icon(Icons.Filled.Search, stringResource(R.string.feed_search))
                }
                actions()
            }
        },
    )
}

/**
 * One app bar button for both Filter and Sort. A dot shows when either differs from the
 * default; tapping opens a small menu that leads to the matching bottom sheet.
 */
@Composable
fun FilterSortButton(
    filterChanged: Boolean,
    sortChanged: Boolean,
    onFilter: () -> Unit,
    onSort: () -> Unit,
    enabled: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    val changed = filterChanged || sortChanged
    val label = stringResource(if (changed) R.string.feed_filter_sort_changed else R.string.feed_filter_sort)
    Box {
        IconButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.semantics { contentDescription = label }) {
            BadgedBox(badge = { if (changed) Badge() }) {
                Icon(Icons.Outlined.Tune, null)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.feed_filter)) },
                leadingIcon = { Icon(Icons.Filled.FilterList, null) },
                trailingIcon = { if (filterChanged) Badge(Modifier.size(8.dp)) },
                onClick = { open = false; onFilter() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.feed_sort)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, null) },
                trailingIcon = { if (sortChanged) Badge(Modifier.size(8.dp)) },
                onClick = { open = false; onSort() },
            )
        }
    }
}
