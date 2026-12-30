package com.ai.tinymodels.feature.server

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import org.json.JSONObject

@Composable
internal fun GuideApi(content: ServerGuideContent, snippets: Map<String, String>, wide: Boolean, copy: (String) -> Unit) {
    val colors = LocalGuideColors.current
    var endpoint by rememberSaveable { mutableStateOf(GuideEndpoint.CHAT) }
    var languageId by rememberSaveable { mutableStateOf("python") }
    var stream by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val selected = content.languages.first { it.id == languageId }
    val reference = content.section("api-reference").blocks
    val fields = reference.first { it.anchor == endpoint.anchor }
    val streaming = endpoint == GuideEndpoint.CHAT && stream
    val response = when (endpoint) {
        GuideEndpoint.MODELS, GuideEndpoint.MODEL -> fields.code.substringBefore("\n\n")
        GuideEndpoint.CHAT -> if (streaming) reference.first { it.anchor == "streaming" }.code.trimEnd()
            else reference.first { it.title == "Completed reply" }.code
    }
    val directCommand = selected.id == "curl" && endpoint == GuideEndpoint.MODELS
    val request = if (directCommand) snippets.getValue("quick") else selected.cmd + " " + endpoint.command(streaming)
    val explanation = stringResource(when (endpoint) {
        GuideEndpoint.MODELS -> R.string.server_guide_read_list
        GuideEndpoint.MODEL -> R.string.server_guide_read_model
        GuideEndpoint.CHAT -> if (streaming) R.string.server_guide_read_stream else R.string.server_guide_read_chat
    })

    GuideHeading(R.string.server_guide_api_example, R.string.server_guide_api_hint)
    GuideColumns(wide, first = {
        GuideTerminalSetup(snippets, copy, includeModel = endpoint != GuideEndpoint.MODELS)
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(stringResource(R.string.server_guide_endpoint), color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            Box {
                Surface(onClick = { menu = true }, modifier = Modifier.fillMaxWidth().testTag("guide-endpoint-menu"),
                    shape = RoundedCornerShape(9.dp), color = colors.background, border = BorderStroke(1.dp, colors.border)) {
                    Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).testTag("guide-title-" + endpoint.anchor)) {
                            GuideLabel(stringResource(endpoint.guideTitle()))
                            Text(endpoint.path, style = MaterialTheme.typography.bodySmall, color = colors.muted)
                        }
                        Icon(Icons.Outlined.ExpandMore, null, tint = colors.muted)
                    }
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    GuideEndpoint.entries.forEach { item ->
                        DropdownMenuItem(text = {
                            Column {
                                Text(stringResource(item.guideTitle()))
                                Text(item.path, style = MaterialTheme.typography.bodySmall)
                            }
                        }, onClick = { endpoint = item; menu = false }, modifier = Modifier.testTag("guide-endpoint-" + item.anchor))
                    }
                }
            }
        }
        GuideSegments(content.languages, selected, { "guide-language-" + it.id }, { lang, tint ->
            Text(lang.label, color = tint, fontWeight = if (lang == selected) FontWeight.Bold else FontWeight.Medium,
                style = MaterialTheme.typography.labelMedium)
        }, { languageId = it.id })
        if (endpoint == GuideEndpoint.CHAT) GuideSegments(listOf(false, true), stream, { if (it) "guide-stream" else "guide-standard" }, { s, tint ->
            Text(stringResource(if (s) R.string.server_guide_streaming else R.string.server_guide_standard),
                color = tint, fontWeight = if (s == stream) FontWeight.Bold else FontWeight.Medium,
                style = MaterialTheme.typography.labelMedium)
        }, { stream = it })

        if (!directCommand) {
            GuideParagraph(stringResource(R.string.server_guide_save_program_first, selected.file))
            GuideProgram(selected, copy)
        }
        GuideSnippet("request", stringResource(R.string.server_guide_request), request, copy)
    }, second = {
        GuideLabel(stringResource(R.string.server_guide_example_response), Modifier.testTag("guide-api-response"))
        GuideParagraph(explanation)
        val formatted = remember(response) { prettyGuideJson(response) }
        GuideSnippet("response", if (streaming) "HTTP 200 · SSE" else "HTTP 200 · JSON", formatted, copy)

        GuideDisclosure("parameters", stringResource(R.string.server_guide_parameters), Icons.Outlined.Tune) {
            GuideTechnicalNotes(reference.first().text)
            GuideLabel(stringResource(endpoint.guideTitle()))
            GuideTechnicalNotes(fields.text)
            if (endpoint == GuideEndpoint.CHAT) {
                GuideSnippet("request-body", stringResource(R.string.server_guide_json_body),
                    chatRequestBody(fields.code, streaming), copy)
                reference.filter { it.title == "Options and limits" || it.anchor == "streaming" }.forEach {
                    GuideLabel(it.title)
                    GuideTechnicalNotes(it.text)
                }
            } else if (endpoint == GuideEndpoint.MODEL) {
                GuideSnippet("not-found", "HTTP 404", prettyGuideJson(fields.code.substringAfter("\n\n")), copy)
            }
        }
        reference.filter { it.anchor in EXTRA_ANCHORS }.forEach { block ->
            GuideDisclosure(block.anchor.orEmpty(), block.title, Icons.Outlined.Code) {
                GuideTechnicalNotes(block.text)
                GuideSnippet(block.anchor.orEmpty(), "cURL", block.code, copy)
            }
        }
    })
}

/** What the server offers besides a plain chat, each with a request that can be copied. */
private val EXTRA_ANCHORS = setOf("photos", "tools", "images", "speech", "embeddings")

private fun GuideEndpoint.guideTitle(): Int = when (this) {
    GuideEndpoint.MODELS -> R.string.server_guide_list_models
    GuideEndpoint.MODEL -> R.string.server_guide_one_model
    GuideEndpoint.CHAT -> R.string.server_guide_send_message
}

@Composable
private fun GuideProgram(language: ServerGuideContent.Language, copy: (String) -> Unit) {
    key(language.id) {
        GuideDisclosure("program", stringResource(R.string.server_guide_program_file, language.file), Icons.Outlined.Code) {
            GuideParagraph(language.requires)
            GuideCopy("program", language.file, language.source, copy, filled = true)
            GuideDisclosure("source", stringResource(R.string.server_guide_view_source), Icons.Outlined.Code) {
                GuideCode(language.source, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
internal fun GuideTechnicalNotes(text: String) {
    text.split(Regex("(?<=[.!?])\\s+")).filter(String::isNotBlank).forEach { GuideParagraph(it) }
}

internal fun chatRequestBody(example: String, stream: Boolean): String =
    runCatching { JSONObject(example).put("stream", stream).toString(2) }.getOrDefault(example)

private fun prettyGuideJson(response: String): String =
    runCatching { JSONObject(response).toString(2) }.getOrDefault(response)
