package com.ai.tinymodels.feature.server

import java.net.URI
import org.json.JSONArray
import org.json.JSONObject

/** Versioned guide and programs come from docs/server-guide; no network, API key or setup token. */
internal class ServerGuideContent private constructor(
    val sections: List<Section>, val languages: List<Language>, val commands: List<Command>,
    private val templates: Map<String, String>
) {
    data class Block(val title: String, val text: String, val code: String, val snippet: String, val anchor: String)
    data class Section(val id: String, val label: String, val blocks: List<Block>)
    data class Language(val id: String, val label: String, val file: String, val requires: String, val cmd: String, val source: String)
    data class Command(val id: String, val label: String)

    fun snippets(baseUrl: String?, modelId: String?): Map<String, String> {
        // Only app-issued client addresses are useful. Never render a setup URL, a userinfo
        // credential, query, fragment, or shell metacharacter in a pasteable shell command.
        val base = validGuideClientUrl(baseUrl) ?: "<base URL ending in /v1>"
        val id = modelId?.takeIf { Regex("[A-Za-z0-9._-]{1,200}").matches(it) } ?: "<exact ID from list>"
        return templates.mapValues { (_, text) -> text.replace("{BASE}",base).replace("{MODEL}",id) }
    }

    companion object {
        fun read(asset: (String) -> String): ServerGuideContent {
            val spec = JSONObject(asset("guide.json"))
            require(spec.getInt("version") == 1)
            val sections = spec.getJSONArray("sections").rows { s ->
                Section(s.getString("id"),s.getString("label"),s.getJSONArray("blocks").rows { b ->
                    Block(b.optString("title"),b.optString("text"),b.optString("code"),b.optString("snippet"),b.optString("anchor"))
                })
            }
            val langs = spec.getJSONArray("languages").rows { l ->
                val file = l.getString("file")
                Language(l.getString("id"),l.getString("label"),file,l.getString("requires"),l.getString("cmd"),asset(file))
            }
            return ServerGuideContent(sections,langs,spec.getJSONArray("commands").rows {
                Command(it.getString("id"),it.getString("label"))
            },listOf("setup","pick","first","quick").associateWith(spec::getString))
        }
        private fun <T> JSONArray.rows(map: (JSONObject) -> T): List<T> = List(length()) { map(getJSONObject(it)) }
    }
}

private val clientPath = Regex("/(?:[A-Za-z0-9_-]+/)?v1")

internal fun validGuideClientUrl(baseUrl: String?): String? = baseUrl?.takeIf { raw ->
    raw.length <= 512 && runCatching {
        val uri = URI(raw)
        uri.scheme in setOf("http", "https") && uri.host != null &&
            uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null &&
            clientPath.matches(uri.rawPath ?: "")
    }.getOrDefault(false)
}
