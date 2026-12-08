package com.ai.tinymodels.feature.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.data.discover.PaperEdition
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PaperEditionControls(edition: PaperEdition, onSelect: (PaperEdition) -> Unit) {
    var dateMenu by remember { mutableStateOf(false) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val today = LocalDate.now(ZoneOffset.UTC)
    val yesterday = today.minusDays(1)
    val currentDate = (edition as? PaperEdition.OnDate)?.date
    val dateLabel = when (currentDate) {
        null -> stringResource(R.string.discover_editions)
        today -> stringResource(R.string.discover_today)
        yesterday -> stringResource(R.string.discover_yesterday)
        else -> publicationDate(currentDate.toString(), LocalResources.current.configuration.locales[0]).orEmpty()
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = edition == PaperEdition.Latest, onClick = { onSelect(PaperEdition.Latest) },
            label = { Text(stringResource(R.string.discover_latest)) })
        FilterChip(selected = edition == PaperEdition.Trending, onClick = { onSelect(PaperEdition.Trending) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.TrendingUp, null) },
            label = { Text(stringResource(R.string.discover_trending)) })
        Box {
            FilterChip(selected = currentDate != null, onClick = { dateMenu = true },
                leadingIcon = { Icon(Icons.Default.CalendarToday, null) }, label = { Text(dateLabel) })
            DropdownMenu(expanded = dateMenu, onDismissRequest = { dateMenu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.discover_today)) }, onClick = {
                    dateMenu = false
                    onSelect(PaperEdition.OnDate(today))
                })
                DropdownMenuItem(text = { Text(stringResource(R.string.discover_yesterday)) }, onClick = {
                    dateMenu = false
                    onSelect(PaperEdition.OnDate(yesterday))
                })
                DropdownMenuItem(text = { Text(stringResource(R.string.discover_choose_date)) }, onClick = {
                    dateMenu = false
                    showPicker = true
                })
            }
        }
    }
    if (showPicker) {
        val latestMillis = today.midnightMillis()
        val selectable = remember(latestMillis) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= latestMillis
            }
        }
        val picker = rememberDatePickerState(initialSelectedDateMillis = (currentDate ?: today).midnightMillis(),
            selectableDates = selectable)
        DatePickerDialog(onDismissRequest = { showPicker = false }, confirmButton = {
            TextButton(enabled = picker.selectedDateMillis != null, onClick = {
                picker.selectedDateMillis?.let { value ->
                    onSelect(PaperEdition.OnDate(Instant.ofEpochMilli(value).atOffset(ZoneOffset.UTC).toLocalDate()))
                }
                showPicker = false
            }) { Text(stringResource(R.string.discover_show_edition)) }
        }, dismissButton = {
            TextButton(onClick = { showPicker = false }) { Text(stringResource(R.string.common_cancel)) }
        }) { DatePicker(picker, modifier = Modifier.padding(bottom = 4.dp)) }
    }
}

private fun LocalDate.midnightMillis() = atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
