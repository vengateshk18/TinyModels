package com.ai.tinymodels.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.theme.colorSchemeFor
import com.ai.tinymodels.domain.model.AppTheme

@Composable
internal fun AppearanceColorControls(
    selectedPalette: AppTheme,
    dark: Boolean,
    wallpaperSupported: Boolean,
    wallpaperActive: Boolean,
    wallpaperColors: ColorScheme?,
    onWallpaperChange: (Boolean) -> Unit,
    onOpenPalettes: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerLowest
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth()
                    .toggleable(
                        value = wallpaperActive,
                        enabled = wallpaperSupported,
                        role = Role.Switch,
                        onValueChange = onWallpaperChange
                    )
                    .padding(horizontal = 15.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.settings_appearance_wallpaper_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        stringResource(R.string.settings_dynamic_color_subtitle),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (wallpaperActive && wallpaperColors != null) {
                        PaletteSwatch(wallpaperColors, Modifier.width(60.dp).height(14.dp))
                    }
                }
                Switch(checked = wallpaperActive, onCheckedChange = null, enabled = wallpaperSupported)
            }
            HorizontalDivider(Modifier.padding(horizontal = 15.dp), color = colors.outlineVariant)
            Row(
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onOpenPalettes)
                    .padding(horizontal = 15.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.settings_color_theme),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        stringResource(
                            if (wallpaperActive) R.string.settings_appearance_palette_overridden
                            else appearancePaletteLabel(selectedPalette)
                        ),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (!wallpaperActive) {
                    PaletteSwatch(colorSchemeFor(selectedPalette, dark), Modifier.width(60.dp).height(16.dp))
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppearancePaletteSheet(
    selected: AppTheme?,
    dark: Boolean,
    onSelect: (AppTheme) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        AppearancePaletteList(selected, dark, onSelect)
    }
}

@Composable
internal fun AppearancePaletteList(
    selected: AppTheme?,
    dark: Boolean,
    onSelect: (AppTheme) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.fillMaxWidth().selectableGroup(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Column(
                Modifier.padding(bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    stringResource(R.string.settings_color_theme_sheet_title),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    stringResource(R.string.settings_color_theme_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
            }
        }
        items(AppTheme.entries.size, key = { AppTheme.entries[it].name }) { index ->
            val theme = AppTheme.entries[index]
            val isSelected = theme == selected
            val shape = RoundedCornerShape(14.dp)
            Surface(
                shape = shape,
                color = colors.surfaceContainerLowest,
                contentColor = colors.onSurface,
                border = if (isSelected) BorderStroke(2.dp, colors.primary) else null
            ) {
                Row(
                    Modifier.fillMaxWidth().clip(shape)
                        .selectable(isSelected, role = Role.RadioButton, onClick = { onSelect(theme) })
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PaletteSwatch(colorSchemeFor(theme, dark), Modifier.width(64.dp).height(24.dp))
                    Text(
                        stringResource(appearancePaletteLabel(theme)),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                    )
                    Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                        if (isSelected) {
                            Icon(
                                Icons.Filled.Check, contentDescription = null,
                                tint = colors.onPrimary,
                                modifier = Modifier.size(22.dp).background(colors.primary, CircleShape).padding(3.dp)
                            )
                        } else {
                            Box(Modifier.size(20.dp).border(1.5.dp, colors.outline, CircleShape))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaletteSwatch(scheme: ColorScheme, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(5.dp)
    val frame = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf(scheme.primary, scheme.secondaryContainer, scheme.tertiary).forEach { color ->
            Box(
                Modifier.weight(1f).fillMaxHeight()
                    .background(color, shape)
                    .border(1.dp, frame, shape)
            )
        }
    }
}

@StringRes
private fun appearancePaletteLabel(theme: AppTheme): Int = when (theme) {
    AppTheme.DEFAULT -> R.string.theme_default
    AppTheme.GITHUB -> R.string.theme_github
    AppTheme.VERCEL -> R.string.theme_vercel
    AppTheme.NIGHT_OWL -> R.string.theme_night_owl
    AppTheme.DRACULA -> R.string.theme_dracula
    AppTheme.NORD -> R.string.theme_nord
    AppTheme.CATPPUCCIN -> R.string.theme_catppuccin
}
