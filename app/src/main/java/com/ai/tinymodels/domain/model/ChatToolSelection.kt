package com.ai.tinymodels.domain.model

/**
 * The tools and skills one chat sends to the model, by tool name and skill id. Web
 * search keeps its own per-chat switch. Stored as short text on the chat row.
 */
data class ChatToolSelection(val tools: Set<String> = emptySet(), val skills: Set<String> = emptySet()) {
    val isEmpty: Boolean get() = tools.isEmpty() && skills.isEmpty()

    fun encode(): String = listOfNotNull(
        tools.takeIf { it.isNotEmpty() }?.sorted()?.joinToString(",", prefix = "$TOOLS="),
        skills.takeIf { it.isNotEmpty() }?.sorted()?.joinToString(",", prefix = "$SKILLS="),
    ).joinToString(";")

    fun withTool(name: String, enabled: Boolean) = copy(tools = if (enabled) tools + name else tools - name)

    fun withSkill(id: String, enabled: Boolean) = copy(skills = if (enabled) skills + id else skills - id)

    companion object {
        private const val TOOLS = "tools"
        private const val SKILLS = "skills"
        val NONE = ChatToolSelection()

        fun decode(text: String?): ChatToolSelection {
            if (text.isNullOrBlank()) return NONE
            val parts = text.split(';').mapNotNull { part ->
                val key = part.substringBefore('=', "").trim()
                if (key.isEmpty()) null
                else key to part.substringAfter('=').split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            }.toMap()
            return ChatToolSelection(parts[TOOLS].orEmpty(), parts[SKILLS].orEmpty())
        }
    }
}
