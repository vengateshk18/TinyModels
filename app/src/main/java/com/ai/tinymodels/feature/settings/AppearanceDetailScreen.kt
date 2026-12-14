package com.ai.tinymodels.feature.settings

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AppearanceNativeAd
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.core.ui.theme.resolveColorScheme
import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode
import kotlinx.coroutines.launch

@Composable
internal fun AppearanceDetailScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current.applicationContext
    val launcher = remember(context) { LauncherIcons(context) }
    var selectedIcon by remember(launcher) { mutableStateOf(launcher.current()) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val iconError = stringResource(R.string.settings_launcher_icon_error)

    AppearanceContent(
        settings = settings,
        selectedIcon = selectedIcon,
        onBack = onBack,
        onSelectMode = { viewModel.setThemeMode(it) },
        onSelectIcon = { icon ->
            if (icon != selectedIcon) {
                val changed = launcher.select(icon)
                selectedIcon = launcher.current()
                if (!changed) scope.launch { snackbar.showSnackbar(iconError) }
            }
        },
        onSelectPalette = { viewModel.setAppTheme(it) },
        onWallpaperChange = { viewModel.setDynamicColor(it) },
        snackbarHost = { SnackbarHost(snackbar) },
        ad = { AppearanceNativeAd() }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceContent(
    settings: AppSettings,
    selectedIcon: LauncherIcon,
    onBack: () -> Unit,
    onSelectMode: (ThemeMode) -> Unit,
    onSelectIcon: (LauncherIcon) -> Unit,
    onSelectPalette: (AppTheme) -> Unit = {},
    onWallpaperChange: (Boolean) -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    ad: @Composable () -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    val wallpaperSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val wallpaperActive = wallpaperSupported && settings.useDynamicColor
    val paletteDark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    var showPaletteSheet by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        containerColor = colors.surfaceContainerLow,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
        snackbarHost = snackbarHost,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.settings_appearance_themes_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surfaceContainerLow),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 520.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 13.dp, vertical = 14.dp)
            ) {
                ThemePreviewPicker(settings, onSelect = onSelectMode)
                Spacer(Modifier.height(14.dp))
                SectionHeading(stringResource(R.string.settings_appearance_colors))
                AppearanceColorControls(
                    selectedPalette = settings.appTheme,
                    dark = paletteDark,
                    wallpaperSupported = wallpaperSupported,
                    wallpaperActive = wallpaperActive,
                    wallpaperColors = if (wallpaperActive) colors else null,
                    onWallpaperChange = onWallpaperChange,
                    onOpenPalettes = { showPaletteSheet = true }
                )
                Spacer(Modifier.height(14.dp))
                LauncherIconPicker(selectedIcon, onSelectIcon)
                ad()
            }
        }
    }
    if (showPaletteSheet) {
        AppearancePaletteSheet(
            selected = settings.appTheme.takeUnless { wallpaperActive },
            dark = paletteDark,
            onSelect = {
                onSelectPalette(it)
                showPaletteSheet = false
            },
            onDismiss = { showPaletteSheet = false }
        )
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(start = 13.dp, bottom = 6.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun ThemePreviewPicker(settings: AppSettings, onSelect: (ThemeMode) -> Unit) {
    val context = LocalContext.current
    val light = remember(context, settings.appTheme, settings.useDynamicColor) {
        resolveColorScheme(context, false, settings.useDynamicColor, settings.appTheme)
    }
    val dark = remember(context, settings.appTheme, settings.useDynamicColor) {
        resolveColorScheme(context, true, settings.useDynamicColor, settings.appTheme)
    }

    SectionHeading(stringResource(R.string.settings_theme))
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Row(
            Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 13.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ThemeMode.entries.forEach { mode ->
                val label = when (mode) {
                    ThemeMode.SYSTEM -> R.string.settings_theme_appearance_auto
                    ThemeMode.LIGHT -> R.string.settings_theme_light
                    ThemeMode.DARK -> R.string.settings_theme_dark
                }
                val selected = mode == settings.themeMode
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                        .selectable(selected, role = Role.RadioButton, onClick = { onSelect(mode) })
                        .padding(horizontal = 2.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    PhoneThemePreview(mode, light, dark, selected)
                    Spacer(Modifier.height(9.dp))
                    Text(
                        stringResource(label),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(9.dp))
                    RadioButton(selected = selected, onClick = null)
                }
            }
        }
    }
}

@Composable
private fun PhoneThemePreview(mode: ThemeMode, light: ColorScheme, dark: ColorScheme, selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    val frame = if (selected) colors.primary else colors.outline
    val shape = RoundedCornerShape(11.dp)
    BoxWithConstraints {
        val width = minOf(49.dp, maxWidth)
        Canvas(Modifier.size(width, width * 1.82f).clip(shape).border(3.dp, frame, shape)) {
            // The same miniature runs under either palette, including both halves of Auto.
            scale(size.width / 54f, size.height / 98f, pivot = Offset.Zero) {
                fun drawPhone(palette: ColorScheme) {
                    fun block(x: Float, y: Float, w: Float, h: Float, opacity: Float) {
                        drawRoundRect(palette.onSurface.copy(alpha = opacity), Offset(x, y),
                            Size(w, h), CornerRadius(h / 2))
                    }
                    drawRect(palette.surface, size = Size(54f, 98f))
                    drawRect(palette.surfaceContainerHighest, Offset(0f, 15f), Size(54f, 10f))
                    block(22f, 8f, 10f, 3f, .10f)
                    block(7f, 18f, 11f, 3f, .22f)
                    for (index in 0..3) {
                        val y = 31f + index * 12
                        drawCircle(palette.onSurface.copy(alpha = .12f), 3.4f, Offset(10f, y))
                        block(17f, y - 3f, if (index == 1) 18f else 23f, 2.6f, .18f)
                        block(17f, y + 1.5f, 12f, 2f, .11f)
                    }
                    drawCircle(palette.primary, 4.8f, Offset(43f, 77f))
                    drawLine(palette.onPrimary, Offset(41f, 77f), Offset(45f, 77f), 1f)
                    drawLine(palette.onPrimary, Offset(43f, 75f), Offset(43f, 79f), 1f)
                    for (index in 0..4) {
                        drawCircle(if (index == 0) palette.primary else palette.onSurface.copy(alpha = .16f),
                            2.4f, Offset(10f + index * 8.5f, 89f))
                    }
                }
                when (mode) {
                    ThemeMode.SYSTEM -> {
                        clipRect(left = 0f, top = 0f, right = 27f, bottom = 98f) { drawPhone(light) }
                        clipRect(left = 27f, top = 0f, right = 54f, bottom = 98f) { drawPhone(dark) }
                    }
                    ThemeMode.LIGHT -> drawPhone(light)
                    ThemeMode.DARK -> drawPhone(dark)
                }
            }
        }
    }
}

@Composable
private fun LauncherIconPicker(selected: LauncherIcon, onSelect: (LauncherIcon) -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val sizePx = with(density) { 44.dp.roundToPx() }
    val colors = MaterialTheme.colorScheme
    val tileShape = RoundedCornerShape(12.dp)
    val iconShape = RoundedCornerShape(11.dp)

    SectionHeading(stringResource(R.string.settings_launcher_icon))
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerLowest
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup().padding(8.dp)) {
            val columns = when {
                density.fontScale >= 1.5f -> 2
                maxWidth < 268.dp -> 3
                else -> LauncherIcon.entries.size
            }
            val gap = 4.dp
            val tileWidth = (maxWidth - gap * (columns - 1)) / columns
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LauncherIcon.entries.chunked(columns).forEach { row ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally)
                    ) {
                        row.forEach { icon ->
                            val isSelected = icon == selected
                            val title = when (icon) {
                                LauncherIcon.CLASSIC -> R.string.settings_icon_classic
                                LauncherIcon.MIDNIGHT -> R.string.settings_icon_midnight
                                LauncherIcon.PORCELAIN -> R.string.settings_icon_porcelain
                                LauncherIcon.STARLIGHT -> R.string.settings_icon_starlight
                                LauncherIcon.CHRISTMAS -> R.string.settings_icon_christmas
                            }
                            val preview = remember(context, icon, sizePx) {
                                launcherIconPreview(context, icon, sizePx)
                            }
                            Surface(
                                modifier = Modifier.width(tileWidth).clip(tileShape)
                                    .selectable(isSelected, role = Role.RadioButton, onClick = { onSelect(icon) }),
                                shape = tileShape,
                                color = if (isSelected) colors.secondaryContainer else colors.surfaceContainerLowest,
                                contentColor = if (isSelected) colors.onSecondaryContainer else colors.onSurface,
                                border = if (isSelected) BorderStroke(1.dp, colors.primary) else null
                            ) {
                                Column(
                                    Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        Modifier.size(44.dp).clip(iconShape).border(1.dp, colors.outlineVariant, iconShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (preview != null) Image(preview, contentDescription = null, modifier = Modifier.fillMaxSize())
                                    }
                                    Text(
                                        stringResource(title),
                                        textAlign = TextAlign.Center,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "Appearance Light", widthDp = 390, heightDp = 780, showBackground = true)
@Composable
private fun AppearanceLightPreview() {
    TinyModelsTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
        AppearanceContent(AppSettings(themeMode = ThemeMode.LIGHT, useDynamicColor = false),
            LauncherIcon.CHRISTMAS, {}, {}, {})
    }
}

@Preview(name = "Appearance Dark • compact landscape", widthDp = 640, heightDp = 360, fontScale = 1.3f)
@Composable
private fun AppearanceDarkPreview() {
    TinyModelsTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        AppearanceContent(AppSettings(themeMode = ThemeMode.SYSTEM, useDynamicColor = false),
            LauncherIcon.MIDNIGHT, {}, {}, {})
    }
}

@Preview(name = "Wallpaper colors on", widthDp = 390, heightDp = 900, apiLevel = 35)
@Composable
private fun AppearanceWallpaperPreview() {
    TinyModelsTheme(themeMode = ThemeMode.LIGHT, dynamicColor = true) {
        AppearanceContent(AppSettings(themeMode = ThemeMode.LIGHT, appTheme = AppTheme.NORD),
            LauncherIcon.CLASSIC, {}, {}, {})
    }
}

@Preview(name = "Color themes", widthDp = 390, heightDp = 710, showBackground = true)
@Composable
private fun AppearancePalettesPreview() {
    TinyModelsTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().padding(top = 14.dp)) {
                AppearancePaletteList(AppTheme.NORD, dark = true, onSelect = {})
            }
        }
    }
}

@Preview(name = "Appearance • large text", widthDp = 320, heightDp = 780, fontScale = 1.8f, locale = "de")
@Composable
private fun AppearanceLargeTextPreview() {
    TinyModelsTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        AppearanceContent(AppSettings(themeMode = ThemeMode.DARK, useDynamicColor = false),
            LauncherIcon.PORCELAIN, {}, {}, {})
    }
}
