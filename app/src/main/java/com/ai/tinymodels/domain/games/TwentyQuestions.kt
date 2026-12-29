package com.ai.tinymodels.domain.games

import org.json.JSONArray
import org.json.JSONObject

enum class TwentyCategory { ANIMAL, FOOD, OBJECT }

enum class TwentyAnswer { YES, NO, SOMETIMES, UNKNOWN }

/** Something the app secretly picks; the model only answers yes/no questions about it. */
data class TwentySecret(val name: String, val aliases: List<String>, val category: TwentyCategory)

object TwentySecrets {
    private fun animal(name: String, vararg aliases: String) = TwentySecret(name, aliases.toList(), TwentyCategory.ANIMAL)
    private fun food(name: String, vararg aliases: String) = TwentySecret(name, aliases.toList(), TwentyCategory.FOOD)
    private fun thing(name: String, vararg aliases: String) = TwentySecret(name, aliases.toList(), TwentyCategory.OBJECT)

    val secrets: List<TwentySecret> = listOf(
        animal("elephant", "elephants"), animal("dolphin", "dolphins"), animal("owl", "owls"),
        animal("penguin", "penguins"), animal("giraffe", "giraffes"), animal("kangaroo", "kangaroos"),
        animal("octopus", "octopuses"), animal("butterfly", "butterflies"), animal("tiger", "tigers"),
        animal("turtle", "turtles", "tortoise"), animal("camel", "camels"), animal("bee", "bees", "honeybee"),
        animal("parrot", "parrots"), animal("frog", "frogs"), animal("horse", "horses"),
        food("banana", "bananas"), food("pizza", "pizzas"), food("carrot", "carrots"), food("rice"),
        food("chocolate"), food("watermelon", "watermelons"), food("bread"), food("cheese"),
        food("ice cream", "icecream"), food("mango", "mangoes", "mangos"), food("egg", "eggs"), food("honey"),
        thing("umbrella", "umbrellas"), thing("bicycle", "bicycles", "bike"), thing("guitar", "guitars"),
        thing("telescope", "telescopes"), thing("toothbrush", "toothbrushes"), thing("lighthouse", "lighthouses"),
        thing("backpack", "backpacks", "rucksack"), thing("kite", "kites"), thing("candle", "candles"),
        thing("scissors", "scissor"), thing("clock", "clocks", "watch"), thing("ladder", "ladders"),
        thing("pillow", "pillows"), thing("camera", "cameras"), thing("piano", "pianos"),
        thing("refrigerator", "fridge", "refrigerators")
    )
}

object TwentyPrompt {
    private val markdown = Regex("[\\x60*_#]")

    fun answer(secret: TwentySecret, question: String): String = buildString {
        appendLine("We are playing 20 Questions. The secret thing is: ${secret.name}.")
        appendLine("The player asks: \"${question.trim().take(200)}\"")
        appendLine("Answer truthfully about a typical ${secret.name}.")
        append("Reply with exactly one word: Yes, No, or Sometimes.")
    }

    fun parse(reply: String): TwentyAnswer? {
        val first = reply.replace(markdown, "").trim().lowercase()
            .split(Regex("[^\\p{L}]+")).firstOrNull(String::isNotEmpty) ?: return null
        return when (first) {
            "yes", "yeah", "yep", "true", "correct" -> TwentyAnswer.YES
            "no", "nope", "false", "not" -> TwentyAnswer.NO
            "sometimes", "maybe", "partly", "partially", "often", "usually" -> TwentyAnswer.SOMETIMES
            else -> null
        }
    }
}

data class TwentyTurn(val question: String, val answer: TwentyAnswer, val guessed: Boolean = false)

/** The player has twenty questions to name the secret; naming it ends the game. */
data class TwentyQuestions(val secret: Int, val turns: List<TwentyTurn> = emptyList(), val gaveUp: Boolean = false, val hints: Int = 0) {
    private val name: String get() = TwentySecrets.secrets[secret].name

    /** Two letters always stay hidden, so the last step is the player's own. */
    val canHint: Boolean get() = outcome == GameOutcome.IN_PROGRESS && hints < name.count(Char::isLetter) - 2

    fun withHint(): TwentyQuestions = if (canHint) copy(hints = hints + 1) else this

    /** The secret with only its first [hints] letters, such as "P E _ _". */
    val letters: String
        get() {
            var shown = 0
            return name.map { if (!it.isLetter()) ' ' else if (shown++ < hints) it.uppercaseChar() else '_' }.joinToString(" ")
        }


    val questionsLeft: Int get() = (MAX_QUESTIONS - turns.size).coerceAtLeast(0)
    val won: Boolean get() = turns.any { it.guessed }
    val outcome: GameOutcome
        get() = when {
            won -> GameOutcome.WIN
            gaveUp || questionsLeft == 0 -> GameOutcome.LOSS
            else -> GameOutcome.IN_PROGRESS
        }

    fun ask(question: String, answer: TwentyAnswer, guessed: Boolean = false): TwentyQuestions? {
        if (outcome != GameOutcome.IN_PROGRESS || question.isBlank()) return null
        return copy(turns = turns + TwentyTurn(question.trim(), if (guessed) TwentyAnswer.YES else answer, guessed))
    }

    fun giveUp(): TwentyQuestions = if (outcome == GameOutcome.IN_PROGRESS) copy(gaveUp = true) else this

    fun encode(): String = JSONObject().put("secret", secret).put("gaveUp", gaveUp).put("hints", hints).put("turns", JSONArray().apply {
        turns.forEach { put(JSONObject().put("q", it.question).put("a", it.answer.name).put("g", it.guessed)) }
    }).toString()

    companion object {
        const val MAX_QUESTIONS = 20
        private val nonLetters = Regex("[^\\p{L}\\p{N} ]")

        fun start(secret: Int) = TwentyQuestions(secret)

        /** True when the question names the secret, such as "Is it a penguin?". */
        fun names(question: String, secret: TwentySecret): Boolean {
            val phrase = " ${question.lowercase().replace(nonLetters, " ").trim().replace(Regex("\\s+"), " ")} "
            return (listOf(secret.name) + secret.aliases).any { " ${it.lowercase()} " in phrase }
        }

        fun decode(text: String): TwentyQuestions {
            val json = JSONObject(text)
            val turns = json.getJSONArray("turns")
            return TwentyQuestions(
                secret = json.getInt("secret"),
                turns = (0 until turns.length()).map { index ->
                    val turn = turns.getJSONObject(index)
                    TwentyTurn(turn.getString("q"), TwentyAnswer.valueOf(turn.getString("a")), turn.optBoolean("g"))
                },
                gaveUp = json.optBoolean("gaveUp"), hints = json.optInt("hints")
            )
        }
    }
}
