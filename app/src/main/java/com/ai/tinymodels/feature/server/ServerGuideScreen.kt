package com.ai.tinymodels.feature.server

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val LocalGuideColors = staticCompositionLocalOf<GuideColors> { error("Missing guide colors") }

@Composable
internal fun ServerGuideScreen(
    onBack: () -> Unit,
    baseUrl: String?,
    modelId: String?,
    onCopy: ((String) -> Unit)? = null,
    access: ServerAccess? = null,
    onOpenClientSetup: (() -> Unit)? = null,
    testConnection: suspend () -> Boolean = AppServerController::testConnection,
) {
    val context = LocalContext.current
    val guideTitle = stringResource(R.string.server_guide_short_title)
    val guide by produceState<ServerGuideContent?>(null, context.assets) {
        value = withContext(Dispatchers.IO) {
            ServerGuideContent.read { file -> context.assets.open(file).bufferedReader().use { it.readText() } }
        }
    }
    val copy: (String) -> Unit = onCopy ?: { text ->
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText(guideTitle, text))
    }
    ServerGuideLayout(guide, onBack, baseUrl, modelId, access, onOpenClientSetup ?: onBack, copy, testConnection,
        footer = { NativeAdSlot(AdPlacement.ServerGuide, verticalSpacing = 12.dp) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ServerGuideLayout(
    guide: ServerGuideContent?, onBack: () -> Unit, baseUrl: String?, modelId: String?,
    access: ServerAccess?, onOpenClientSetup: () -> Unit, copy: (String) -> Unit,
    testConnection: suspend () -> Boolean, initialPage: GuidePage = GuidePage.SETUP,
    footer: @Composable () -> Unit = {},
) {
    val colors = serverGuideColors(MaterialTheme.colorScheme)
    var page by rememberSaveable { mutableStateOf(initialPage) }
    // Store local reading position for each tab while preserving Android's Back behavior.
    val setupScroll = rememberScrollState()
    val apiScroll = rememberScrollState()
    val helpScroll = rememberScrollState()
    val stateHolder = rememberSaveableStateHolder()
    val safeUrl = remember(baseUrl) { validGuideClientUrl(baseUrl) }
    CompositionLocalProvider(LocalGuideColors provides colors) {
        Scaffold(containerColor = colors.background, topBar = {
            Column(Modifier.background(colors.top).windowInsetsPadding(WindowInsets.safeDrawing.only(
                WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("guide-back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back), tint = colors.text)
                    }
                    Text(stringResource(R.string.server_guide_short_title), Modifier.padding(start = 12.dp, end = 12.dp),
                        color = colors.text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 10.dp)) {
                    GuidePage.entries.forEach { tab ->
                        val selected = page == tab
                        Column(Modifier.weight(1f)
                            .selectable(selected, role = Role.Tab, onClick = { page = tab })
                            .testTag("guide-tab-"+tab.name.lowercase()),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.heightIn(min = 43.dp).padding(horizontal = 3.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center) {
                                Text(stringResource(when (tab) {
                                    GuidePage.SETUP -> R.string.server_guide_tab_setup
                                    GuidePage.API -> R.string.server_guide_tab_api
                                    GuidePage.HELP -> R.string.server_guide_tab_help
                                }), color = if (selected) colors.accent else colors.muted,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                            }
                            Spacer(Modifier.fillMaxWidth().height(4.dp).background(
                                if (selected) colors.accent else Color.Transparent,
                                RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)))
                        }
                    }
                }
                HorizontalDivider(color = colors.border)
            }
        }) { inset ->
            val content = guide
            if (content == null) {
                Box(Modifier.padding(inset).fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.accent)
                }
            } else {
                val scroll = when (page) { GuidePage.SETUP -> setupScroll; GuidePage.API -> apiScroll; GuidePage.HELP -> helpScroll }
                Box(Modifier.padding(inset).fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
                    val tag = Modifier.widthIn(max = 1080.dp).fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp)
                    // The footer sits outside the tabs, so switching tabs keeps the same ad.
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BoxWithConstraints(tag) {
                        val wide = serverGuideUsesTwoColumns(maxWidth.value.toInt() + 36, LocalDensity.current.fontScale)
                        val element = Modifier.fillMaxWidth().testTag(if (wide) "guide-layout-wide" else "guide-layout-stack")
                        stateHolder.SaveableStateProvider(page.name) {
                            Column(element, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                val snippets = remember(content, safeUrl, modelId) { content.snippets(safeUrl,modelId) }
                                when (page) {
                                    GuidePage.SETUP -> GuideSetup(content, snippets, wide, safeUrl, access, copy, onOpenClientSetup) { page = GuidePage.API }
                                    GuidePage.API -> GuideApi(content, snippets, wide, copy)
                                    GuidePage.HELP -> GuideHelp(content, wide, safeUrl, onOpenClientSetup, testConnection)
                                }
                                Spacer(Modifier.height(5.dp))
                            }
                        }
                    }
                    Box(Modifier.widthIn(max = 1080.dp).fillMaxWidth().padding(horizontal = 18.dp)) { footer() }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GuideColumns(
    wide: Boolean,
    first: @Composable ColumnScope.() -> Unit,
    second: @Composable ColumnScope.() -> Unit,
) {
    val gaps = Arrangement.spacedBy(14.dp)
    if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = gaps, content = first)
        Column(Modifier.weight(1f), verticalArrangement = gaps, content = second)
    } else Column(Modifier.fillMaxWidth(), verticalArrangement = gaps) {
        first()
        second()
    }
}

@Composable
internal fun GuideHeading(@StringRes title: Int, @StringRes subtitle: Int? = null) {
    val colors = LocalGuideColors.current
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(stringResource(title), Modifier.semantics { heading() }, color = colors.text,
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        if (subtitle != null) Text(stringResource(subtitle), color = colors.muted, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun GuideCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalGuideColors.current
    Surface(modifier.fillMaxWidth(), color = colors.card, contentColor = colors.text,
        border = BorderStroke(1.dp, colors.border), shape = RoundedCornerShape(12.dp)) {
        Column(content = content)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> GuideSegments(choices: List<T>, selected: T, tag: (T) -> String, label: @Composable (T, Color) -> Unit, change: (T) -> Unit) {
    val colors = LocalGuideColors.current
    Surface(Modifier.fillMaxWidth(), color = colors.card, border = BorderStroke(1.dp, colors.border),
        shape = RoundedCornerShape(10.dp)) {
        val row = Modifier.fillMaxWidth().padding(3.dp).selectableGroup()
        val choice: @Composable (T, Modifier) -> Unit = { item, modifier ->
            val active = selected == item
            val shape = RoundedCornerShape(8.dp)
            Surface(modifier.testTag(tag(item)).selectable(active, role=Role.Tab, onClick={ change(item) }),
                color = if (active) colors.selected.container else Color.Transparent, shape = shape) {
                Box(Modifier.heightIn(min=43.dp).padding(horizontal=4.dp,vertical=4.dp), contentAlignment=Alignment.Center) {
                    label(item, if (active) colors.selected.content else colors.muted)
                }
            }
        }
        if (LocalDensity.current.fontScale > 1.3f) {
            FlowRow(row, horizontalArrangement = Arrangement.spacedBy(5.dp), maxItemsInEachRow = 2) {
                choices.forEach { choice(it, Modifier.weight(1f)) }
            }
        } else Row(row) { choices.forEach { choice(it, Modifier.weight(1f)) } }
    }
}

@Composable
internal fun GuideCopy(
    id: String, label: String, text: String, copy: (String) -> Unit,
    modifier: Modifier = Modifier, filled: Boolean = false, @StringRes caption: Int = R.string.server_guide_copy,
) {
    val colors = LocalGuideColors.current
    var copied by remember(text) { mutableStateOf(false) }
    val description = stringResource(R.string.server_guide_copy_label, label)
    val content: @Composable RowScope.() -> Unit = {
        Icon(Icons.Outlined.ContentCopy, null, Modifier.size(15.dp))
        Spacer(Modifier.width(7.dp))
        if (copied) Text(stringResource(R.string.server_copied), Modifier.testTag("guide-confirm-"+id)
            .semantics { liveRegion = LiveRegionMode.Polite })
        else Text(stringResource(caption))
    }
    val tag = modifier.testTag("guide-copy-"+id).semantics { contentDescription = description }
    val shape = RoundedCornerShape(8.dp)
    val action = { copy(text); copied = true }
    val padding = PaddingValues(horizontal = 11.dp, vertical = 7.dp)
    if (filled) Button(onClick = action, modifier = tag, shape = shape, contentPadding = padding,
        colors = ButtonDefaults.buttonColors(containerColor=colors.action.container,contentColor=colors.action.content), content=content)
    else OutlinedButton(onClick = action, modifier = tag, shape = shape, contentPadding = padding,
        colors = ButtonDefaults.outlinedButtonColors(contentColor=colors.accent), border=BorderStroke(1.dp, colors.border), content=content)
}

private val syntax = Regex("""("(?:[^"\\]|\\.)*"|'[^'\n]*'|\b(?:import|from|def|func|const|return|export|curl|if|else|package|true|false)\b)""")

@Composable
internal fun GuideCode(
    text: String, modifier: Modifier = Modifier, plainColor: Color? = null,
) {
    val colors = LocalGuideColors.current
    val marked = remember(text, colors, plainColor) { buildAnnotatedString {
        append(text)
        if (plainColor == null) syntax.findAll(text).forEach { token ->
            val literal = token.value.startsWith('"') || token.value.startsWith('\'')
            addStyle(SpanStyle(color=if (literal) colors.literal else colors.accent), token.range.first, token.range.last + 1)
        }
    } }
    SelectionContainer(modifier) {
        Text(marked, color = plainColor ?: colors.text, softWrap = true,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace,
                fontSize = 13.sp, lineHeight = 20.sp, textDirection = TextDirection.Ltr))
    }
}

@Composable
internal fun GuideLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = LocalGuideColors.current.text, fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.titleSmall)
}

@Composable
internal fun GuideSnippet(id: String, label: String, text: String, copy: (String) -> Unit) {
    val colors = LocalGuideColors.current
    GuideCard {
        Row(
            Modifier.fillMaxWidth().background(colors.subtle).padding(start = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GuideLabel(label, Modifier.weight(1f))
            GuideCopy(id, label, text, copy)
        }
        GuideCode(text, Modifier.fillMaxWidth().padding(12.dp).testTag("guide-code-$id"))
    }
}
