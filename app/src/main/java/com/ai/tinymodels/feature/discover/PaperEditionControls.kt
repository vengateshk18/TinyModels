package com.ai.tinymodels.feature.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.data.discover.PaperEdition
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * The Edition group of the paper Filter sheet: Latest, Trending, Today, Yesterday and any
 * other date from the date picker. [onSelect] only changes the sheet's draft.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PaperEditionChips(selected: PaperEdition, onSelect: (PaperEdition) -> Unit) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val today = LocalDate.now(ZoneOffset.UTC)
    val choice = editionChoice(selected, today)
    val selectedDate = (selected as? PaperEdition.OnDate)?.date
    val pickedLabel = selectedDate?.takeIf { choice == EditionChoice.PICKED }
        ?.let { publicationDate(it.toString(), LocalResources.current.configuration.locales[0]) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetChip(choice == EditionChoice.LATEST, stringResource(R.string.discover_latest)) {
            onSelect(PaperEdition.Latest)
        }
        SheetChip(choice == EditionChoice.TRENDING, stringResource(R.string.discover_trending),
            Icons.AutoMirrored.Filled.TrendingUp) { onSelect(PaperEdition.Trending) }
        SheetChip(choice == EditionChoice.TODAY, stringResource(R.string.discover_today)) {
            onSelect(PaperEdition.OnDate(today))
        }
        SheetChip(choice == EditionChoice.YESTERDAY, stringResource(R.string.discover_yesterday)) {
            onSelect(PaperEdition.OnDate(today.minusDays(1)))
        }
        SheetChip(choice == EditionChoice.PICKED, pickedLabel ?: stringResource(R.string.discover_choose_date),
            Icons.Filled.CalendarToday) { showPicker = true }
    }
    if (showPicker) {
        val latestMillis = today.midnightMillis()
        val selectable = remember(latestMillis) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= latestMillis
            }
        }
        val picker = rememberDatePickerState(initialSelectedDateMillis = (selectedDate ?: today).midnightMillis(),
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

/** A Filter sheet chip: a check marks the selection unless the chip has its own [icon]. */
@Composable
internal fun SheetChip(selected: Boolean, label: String, icon: ImageVector? = null, onClick: () -> Unit) {
    val leading = icon ?: Icons.Filled.Check.takeIf { selected }
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = leading?.let { vector ->
            { Icon(vector, null, Modifier.size(FilterChipDefaults.IconSize)) }
        },
    )
}

private fun LocalDate.midnightMillis() = atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
