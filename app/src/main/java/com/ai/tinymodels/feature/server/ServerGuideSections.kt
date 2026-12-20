package com.ai.tinymodels.feature.server

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GuideSetup(
    content: ServerGuideContent, snippets: Map<String, String>, wide: Boolean, baseUrl: String?,
    access: ServerAccess?, copy: (String) -> Unit, onOpenClientSetup: () -> Unit, onOpenApi: () -> Unit,
) {
    val colors = LocalGuideColors.current
    var selectedMode by rememberSaveable(access) { mutableStateOf(access ?: ServerAccess.PHONE) }
    val mode = selectedMode.releasedAccess()
    GuideHeading(R.string.server_guide_connect)
    GuideColumns(wide, first = {
        GuideStatus(baseUrl, copy)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.server_guide_access_mode), color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            GuideSegments(serverAccessModes(), mode, { "guide-access-"+it.name.lowercase() }, { entry, tint ->
                val res = when (entry) {
                    ServerAccess.PHONE -> R.string.server_phone
                    ServerAccess.WIFI -> R.string.server_wifi
                    ServerAccess.INTERNET -> R.string.server_internet
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(when (entry) {
                        ServerAccess.PHONE -> Icons.Outlined.Smartphone
                        ServerAccess.WIFI -> Icons.Outlined.Wifi
                        ServerAccess.INTERNET -> Icons.Outlined.Language
                    }, null, Modifier.size(17.dp), tint = tint)
                    Text(stringResource(res), color = tint,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (entry == mode) FontWeight.Bold else FontWeight.Medium, textAlign = TextAlign.Center)
                }
            }, { selectedMode = it })
        }
        GuideStep(1, R.string.server_guide_start_sharing,
            stringResource(if (baseUrl == null) R.string.server_guide_start_hint else R.string.server_guide_keep_running))
        val modeHints = when (mode) {
            ServerAccess.PHONE -> listOf(R.string.server_phone_hint)
            ServerAccess.WIFI -> listOf(R.string.server_wifi_reach, R.string.server_wifi_hint)
            ServerAccess.INTERNET -> listOf(R.string.server_internet_reach, R.string.server_internet_hint)
        }
        modeHints.forEach { GuideParagraph(stringResource(it)) }
        HorizontalDivider(color = colors.border)
        GuideStep(2, R.string.server_guide_copy_url_key, stringResource(R.string.server_guide_copy_url_hint)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (baseUrl != null) {
                    GuideCopy("url-action", stringResource(R.string.server_base_url), baseUrl, copy,
                        filled = true, caption = R.string.server_guide_copy_url)
                }
                GuideAction(
                    if (baseUrl == null) R.string.server_guide_open_detail else R.string.server_guide_open_client,
                    Icons.AutoMirrored.Outlined.OpenInNew, onOpenClientSetup, filled = baseUrl == null,
                    modifier = Modifier.testTag("guide-open-client-setup"))
            }
        }
        HorizontalDivider(color = colors.border)
        GuideStep(3, R.string.server_guide_list_models, stringResource(R.string.server_guide_read_list))
    }, second = {
        GuideTerminalSetup(snippets, copy, includeModel = false)
        val firstRequest = snippets.getValue("quick")
        GuideCard {
            Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(38.dp).background(colors.selected.container,RoundedCornerShape(7.dp)),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Terminal, null, Modifier.size(21.dp), tint = colors.selected.content)
                    }
                    Column {
                        GuideLabel(stringResource(R.string.server_guide_list_models))
                        Text(stringResource(R.string.server_guide_list_hint), color = colors.muted,
                            style=MaterialTheme.typography.bodySmall)
                    }
                }
                GuideCode(firstRequest, Modifier.fillMaxWidth().background(colors.subtle, RoundedCornerShape(7.dp))
                    .padding(10.dp).testTag("guide-code-first"))
                GuideCopy("first", stringResource(R.string.server_guide_list_models), firstRequest, copy)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = colors.accent)
                    Text(stringResource(R.string.server_guide_auth_hint), color = colors.muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        GuideDisclosure("quickstart", stringResource(R.string.server_guide_quickstart), Icons.AutoMirrored.Outlined.MenuBook) {
            GuideParagraph(stringResource(R.string.server_guide_read_chat))
            GuideSnippet("pick", stringResource(R.string.server_model), snippets.getValue("pick"), copy)
            GuideSnippet("first-chat", stringResource(R.string.server_guide_send_message), snippets.getValue("first"), copy)
            GuideAction(R.string.server_guide_examples, Icons.Outlined.Code, onOpenApi)
        }
        GuideDisclosure("modes", stringResource(R.string.server_guide_modes), Icons.Outlined.Language) {
            modesForSelection(content,mode).forEach {
                GuideLabel(it.title); GuideTechnicalNotes(it.text)
            }
        }
    })
}

private fun modesForSelection(content: ServerGuideContent, access: ServerAccess): List<ServerGuideContent.Block> {
    val blocks = content.section("connection-modes").blocks
    val range = when (access) {
        ServerAccess.PHONE -> 0..0
        ServerAccess.WIFI -> 1..1
        ServerAccess.INTERNET -> 2..5
    }
    return blocks.filterIndexed { index, _ -> index in range || index == blocks.lastIndex }
}

@Composable
private fun GuideStatus(baseUrl: String?, copy: (String) -> Unit) {
    val colors = LocalGuideColors.current
    val foreground = if (baseUrl != null) colors.live.content else colors.muted
    Surface(Modifier.fillMaxWidth().testTag("guide-server-status"),
        shape = RoundedCornerShape(10.dp), color = if (baseUrl != null) colors.live.container else colors.subtle,
        contentColor = foreground) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
            Row(Modifier.heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(9.dp).background(foreground, CircleShape))
                Text(stringResource(if (baseUrl == null) R.string.server_stopped else R.string.server_active),
                    Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                if (baseUrl != null) {
                    val label = stringResource(R.string.server_copy, stringResource(R.string.server_base_url))
                    var copied by remember(baseUrl) { mutableStateOf(false) }
                    IconButton(onClick = { copy(baseUrl); copied = true }, modifier = Modifier.testTag("guide-copy-address")) {
                        Icon(if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                            contentDescription = if (copied) stringResource(R.string.server_copied) else label,
                            modifier = Modifier.size(19.dp).semantics { liveRegion = LiveRegionMode.Polite })
                    }
                }
            }
            if (baseUrl != null) GuideCode(baseUrl, Modifier.fillMaxWidth().padding(bottom = 8.dp), plainColor = foreground)
        }
    }
}

@Composable
private fun GuideStep(number: Int, @StringRes title: Int, description: String, action: (@Composable () -> Unit)? = null) {
    val colors = LocalGuideColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.size(31.dp).background(colors.selected.container,CircleShape), contentAlignment=Alignment.Center) {
            Text(number.toString(), fontWeight=FontWeight.ExtraBold, color=colors.selected.content)
        }
        Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(2.dp)) {
            Text(stringResource(title), color=colors.text, fontWeight=FontWeight.ExtraBold,
                style=MaterialTheme.typography.titleMedium)
            Text(description, color=colors.muted, style=MaterialTheme.typography.bodyMedium)
            if (action != null) { Spacer(Modifier.height(4.dp)); action() }
        }
    }
}

@Composable
internal fun GuideAction(@StringRes label: Int, icon: ImageVector, click: () -> Unit,
    modifier: Modifier = Modifier, filled: Boolean = false, enabled: Boolean = true) {
    val colors = LocalGuideColors.current
    val shape = RoundedCornerShape(8.dp)
    val pad = PaddingValues(horizontal=11.dp,vertical=8.dp)
    val content: @Composable RowScope.() -> Unit = {
        Icon(icon,null,Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(label))
    }
    if (filled) Button(click, modifier, enabled=enabled, shape=shape,
        colors=ButtonDefaults.buttonColors(containerColor=colors.action.container,contentColor=colors.action.content),
        contentPadding=pad,content=content)
    else OutlinedButton(click,modifier,enabled=enabled, shape=shape,
        colors=ButtonDefaults.outlinedButtonColors(contentColor=colors.accent),
        border=BorderStroke(1.dp,colors.accent),contentPadding=pad,content=content)
}

@Composable
internal fun GuideTerminalSetup(snippets: Map<String, String>, copy: (String) -> Unit, includeModel: Boolean) {
    GuideDisclosure("terminal", stringResource(R.string.server_guide_terminal_setup), Icons.Outlined.Terminal) {
        GuideParagraph(stringResource(R.string.server_guide_terminal_instructions))
        GuideSnippet("setup", stringResource(R.string.server_guide_copy_url_key), snippets.getValue("setup"), copy)
        if (includeModel) {
            GuideParagraph(stringResource(R.string.server_guide_read_list))
            GuideSnippet("pick", stringResource(R.string.server_model), snippets.getValue("pick"), copy)
        }
    }
}

@Composable
internal fun GuideParagraph(text: String) {
    Text(text,color=LocalGuideColors.current.muted,style=MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun GuideDisclosure(
    id: String, title: String, icon: ImageVector, initiallyExpanded: Boolean = false, content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalGuideColors.current
    var expanded by rememberSaveable(id) { mutableStateOf(initiallyExpanded) }
    val state = stringResource(if (expanded) R.string.server_guide_expanded else R.string.server_guide_collapsed)
    GuideCard {
        Surface(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth().testTag("guide-disclosure-"+id)
            .semantics { stateDescription = state },color=if (expanded) colors.subtle else Color.Transparent) {
            Row(Modifier.fillMaxWidth().heightIn(min=49.dp).padding(horizontal=14.dp,vertical=7.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Icon(icon,null,Modifier.size(22.dp),tint=if (expanded) colors.accent else colors.muted)
                Text(title,Modifier.weight(1f).semantics { heading() },color=colors.text,fontWeight=FontWeight.ExtraBold,
                    style=MaterialTheme.typography.titleMedium)
                Icon(if(expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,null,
                    Modifier.size(19.dp),tint=colors.muted)
            }
        }
        if (expanded) Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(9.dp),content=content)
    }
}

@Composable
internal fun GuideHelp(
    content: ServerGuideContent, wide: Boolean, baseUrl: String?, onOpenClientSetup: () -> Unit,
    testConnection: suspend () -> Boolean,
) {
    val blocks = content.section("troubleshooting").blocks
    val wifi = content.section("connection-modes")
    val colors = LocalGuideColors.current
    val scope = rememberCoroutineScope()
    var running by remember(baseUrl) { mutableStateOf(false) }
    var result by remember(baseUrl) { mutableStateOf<Boolean?>(null) }
    GuideHeading(R.string.server_guide_troubleshooting)
    GuideColumns(wide, first = {
        GuideDisclosure("connect",stringResource(R.string.server_guide_cant_connect),Icons.Outlined.WarningAmber,initiallyExpanded=true) {
            GuideParagraph(stringResource(R.string.server_guide_check_running))
            GuideParagraph(stringResource(R.string.server_guide_copy_url_hint))
            if (baseUrl != null) GuideAction(
                if (running) R.string.server_testing else R.string.server_test_connection,
                Icons.Outlined.Wifi, filled=true, enabled=!running,
                modifier=Modifier.testTag("guide-test-connection"),
                click = { scope.launch {
                    running = true
                    result = null
                    try { result = testConnection() } finally { running = false }
                } })
            else GuideAction(R.string.server_guide_open_detail,Icons.AutoMirrored.Outlined.OpenInNew,onOpenClientSetup,filled=true)
            result?.let { success ->
                Text(stringResource(if (success) R.string.server_test_ok else R.string.server_test_failed),
                    Modifier.testTag("guide-test-result").semantics { liveRegion=LiveRegionMode.Polite },
                    color=if (success) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }, second = {
        GuideDisclosure("401",stringResource(R.string.server_guide_key_rejected),Icons.Outlined.VerifiedUser) {
            GuideTechnicalNotes(blocks.first { it.title.startsWith("401") }.text)
        }
        GuideDisclosure("503",stringResource(R.string.server_guide_unavailable),Icons.Outlined.Layers) {
            GuideTechnicalNotes(blocks.first { it.title.startsWith("503") }.text)
        }
        GuideDisclosure("more",stringResource(R.string.server_guide_more_errors),Icons.Outlined.Info) {
            blocks.filter { !it.title.startsWith("401") && !it.title.startsWith("503") }.forEach {
                GuideLabel(it.title); GuideTechnicalNotes(it.text)
            }
            GuideLabel(wifi.blocks.last().title); GuideParagraph(wifi.blocks.last().text)
        }
    })
}

internal fun ServerGuideContent.section(id: String) = sections.single { it.id == id }
