package com.ai.tinymodels.core.inference.skills

/**
 * Reads a SKILL.md file in the Agent Skills format: YAML front matter with `name` and
 * `description` (and optionally `allowed-tools`), followed by Markdown instructions.
 * Only the simple YAML that skill files use is understood: `key: value`, quoted values
 * and folded (`>`) or literal (`|`) blocks.
 */
object SkillParser {
    private val FIELD = Regex("^([A-Za-z][A-Za-z0-9_-]*)\\s*:\\s*(.*)$")

    fun parse(text: String): SkillParseResult {
        val lines = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').lines()
        val start = lines.indexOfFirst { it.isNotBlank() }
        if (start < 0 || lines[start].trim() != "---") return problem(SkillProblem.NO_FRONTMATTER)
        val end = (start + 1 until lines.size).firstOrNull { lines[it].trim() == "---" }
            ?: return problem(SkillProblem.NO_FRONTMATTER)
        val fields = frontMatter(lines.subList(start + 1, end))
        val name = fields["name"].orEmpty().trim()
        val id = idFor(name) ?: return problem(SkillProblem.NO_NAME)
        val description = fields["description"].orEmpty().trim()
        if (description.isEmpty()) return problem(SkillProblem.NO_DESCRIPTION)
        val instructions = lines.drop(end + 1).joinToString("\n").trim()
        if (instructions.isEmpty()) return problem(SkillProblem.NO_INSTRUCTIONS)
        val tools = fields["allowed-tools"].orEmpty().split(Regex("[\\s,]+")).filter { it.isNotBlank() }.toSet()
        val skill = Skill(id, name, description, instructions, tools, builtIn = false)
        val cost = SkillBudget.cost(skill)
        if (cost > SkillBudget.MAX_TOKENS_PER_SKILL) return SkillParseResult.Problem(SkillProblem.TOO_LONG, cost)
        return SkillParseResult.Ok(skill)
    }

    private fun problem(reason: SkillProblem) = SkillParseResult.Problem(reason)

    /** A file-safe id from the name; names in other scripts get a stable hashed id. */
    private fun idFor(name: String): String? {
        val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(64).trim('-')
        val id = when {
            slug.isNotEmpty() -> slug
            name.any { it.isLetter() } -> "skill-" + Integer.toHexString(name.hashCode())
            else -> return null
        }
        return if (id.startsWith("builtin-")) "user-$id" else id
    }

    private fun frontMatter(lines: List<String>): Map<String, String> {
        val fields = mutableMapOf<String, String>()
        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            index++
            if (line.startsWith(" ") || line.startsWith("\t")) continue
            val match = FIELD.find(line) ?: continue
            var value = match.groupValues[2].trim()
            if (value.isEmpty() || value.first() in ">|") {
                val block = mutableListOf<String>()
                while (index < lines.size && (lines[index].startsWith(" ") || lines[index].startsWith("\t") || lines[index].isBlank())) {
                    block += lines[index].trim()
                    index++
                }
                value = if (value.startsWith("|")) block.joinToString("\n").trim()
                else block.filter { it.isNotEmpty() }.joinToString(" ")
            }
            fields[match.groupValues[1].lowercase()] = unquote(value)
        }
        return fields
    }

    private fun unquote(value: String): String =
        if (value.length >= 2 && value.first() == value.last() && value.first() in "\"'") value.substring(1, value.length - 1)
        else value
}
