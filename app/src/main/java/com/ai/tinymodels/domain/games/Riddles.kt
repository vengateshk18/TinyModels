package com.ai.tinymodels.domain.games

import org.json.JSONArray
import org.json.JSONObject

/** A riddle answer the app knows, with a hand-written riddle for when the model's attempt is unusable. */
data class Riddle(val answer: String, val aliases: List<String>, val fallback: String)

object RiddleBank {
    val riddles: List<Riddle> = listOf(
        Riddle("shadow", listOf("shadows"), "I follow you all day in the sun, but I disappear when the lights go out."),
        Riddle("echo", listOf("echoes"), "I speak without a mouth and hear without ears. Call me in a canyon and I answer back."),
        Riddle("candle", listOf("candles"), "I am tall when I am young and short when I am old. I glow while I melt away."),
        Riddle("piano", listOf("pianos"), "I have many keys but open no doors. Press me and I sing."),
        Riddle("map", listOf("maps"), "I have cities but no houses, forests but no trees, and water but no fish."),
        Riddle("clock", listOf("clocks", "watch"), "I have hands but cannot clap, and a face that never smiles."),
        Riddle("towel", listOf("towels"), "The more I dry, the wetter I become."),
        Riddle("egg", listOf("eggs"), "I must be broken before you can use me for breakfast."),
        Riddle("sponge", listOf("sponges"), "I am full of holes, yet I can hold a lot of water."),
        Riddle("keyboard", listOf("keyboards"), "I have keys that open nothing, a space with no room, and you can enter but never leave."),
        Riddle("footsteps", listOf("footstep", "steps"), "The more of me you take, the more of me you leave behind."),
        Riddle("bottle", listOf("bottles"), "I have a neck but no head, and I wear a cap to keep my drink inside."),
        Riddle("needle", listOf("needles"), "I have one eye but cannot see. I pull thread through cloth."),
        Riddle("comb", listOf("combs"), "I have teeth but never bite. I tidy your hair every morning."),
        Riddle("moon", listOf("the moon"), "I light the night but I am not a lamp. I change my shape through the month."),
        Riddle("rainbow", listOf("rainbows"), "I appear after the rain with seven colors, and you can never reach my end."),
        Riddle("fire", listOf("flame", "flames"), "Feed me and I grow, give me water and I die."),
        Riddle("secret", listOf("secrets"), "If you share me, I no longer exist."),
        Riddle("silence", listOf("quiet"), "Say my name and I break at once."),
        Riddle("stamp", listOf("stamps", "postage stamp"), "I can travel around the world while staying in one corner."),
        Riddle("pillow", listOf("pillows", "cushion"), "I am soft and full of feathers, and you lay your head on me every night."),
        Riddle("umbrella", listOf("umbrellas"), "I open when it pours and close when it is dry. I keep your head from getting wet."),
        Riddle("time", listOf("the time"), "I fly without wings, and once I pass you can never get me back."),
        Riddle("ice", listOf("ice cube"), "I am water that you can stand on, and I disappear in the warm sun."),
        Riddle("book", listOf("books", "novel"), "I have a spine but no bones and many leaves but no branches."),
        Riddle("mirror", listOf("mirrors"), "I show you your face, but if you wave I wave back from the wrong side."),
        Riddle("bridge", listOf("bridges"), "I let you cross the river without a boat or getting wet."),
        Riddle("coin", listOf("coins"), "I have a head and a tail but no body, and I fit in your pocket."),
        Riddle("snowman", listOf("snowmen"), "I am built in winter with a carrot nose and melt away in spring."),
        Riddle("honey", listOf(), "Bees make me sweet and golden, and I never really spoil.")
    )
}

object Riddles {
    private val nonLetters = Regex("[^\\p{L}\\p{N} ]")
    private val spaces = Regex("\\s+")

    /** True when [guess] names the answer, ignoring articles, plurals and punctuation. */
    fun matches(guess: String, riddle: Riddle): Boolean {
        val words = normalize(guess)
        if (words.isEmpty()) return false
        val phrase = " ${words.joinToString(" ")} "
        return (listOf(riddle.answer) + riddle.aliases).any { answer ->
            val target = normalize(answer).joinToString(" ")
            target.isNotEmpty() && (" $target " in phrase || " ${target}s " in phrase || " ${target}es " in phrase)
        }
    }

    private fun normalize(text: String): List<String> =
        text.lowercase().replace(nonLetters, " ").trim().split(spaces).filter { it.isNotEmpty() && it !in articles }

    private val articles = setOf("a", "an", "the", "my", "your")
}

object RiddlePrompt {
    private val markdown = Regex("[\\x60*_#]")
    private val label = Regex("""^riddle\s*:\s*""", RegexOption.IGNORE_CASE)

    fun write(riddle: Riddle): String = buildString {
        appendLine("Write a short riddle in English whose answer is \"${riddle.answer}\".")
        appendLine("Use two or three short lines of clues. Never write the answer or any form of it.")
        append("Reply with the riddle only.")
    }

    fun hint(riddle: Riddle, text: String): String = buildString {
        appendLine("Riddle: $text")
        appendLine("The answer is \"${riddle.answer}\". Give the player one extra clue in one sentence.")
        append("Never write the answer or any form of it. Reply with the clue only.")
    }

    /** The model's riddle, or null when it is too short, too long or reveals the answer. */
    fun clean(reply: String, riddle: Riddle): String? {
        val text = reply.replace(markdown, "").lineSequence().map(String::trim).filter(String::isNotEmpty)
            .joinToString("\n").replace(label, "").trim().trim('"').trim()
        val answers = listOf(riddle.answer) + riddle.aliases
        if (text.length < 12 || answers.any { text.contains(it, ignoreCase = true) }) return null
        return text.take(320)
    }
}

enum class RiddleRoundState { PLAYING, SOLVED, MISSED }

data class RiddleRound(
    val riddle: Int,
    val text: String = "",
    val guesses: List<String> = emptyList(),
    val hint: String? = null,
    val state: RiddleRoundState = RiddleRoundState.PLAYING
)

/** Five riddles in a row; three guesses each; solving three wins the session. */
data class RiddleGame(val rounds: List<RiddleRound>, val index: Int = 0) {
    val round: RiddleRound get() = rounds[index]
    val solved: Int get() = rounds.count { it.state == RiddleRoundState.SOLVED }
    val finished: Boolean get() = index == rounds.lastIndex && round.state != RiddleRoundState.PLAYING
    val outcome: GameOutcome
        get() = when {
            !finished -> GameOutcome.IN_PROGRESS
            solved >= WIN_SOLVES -> GameOutcome.WIN
            else -> GameOutcome.LOSS
        }

    fun withText(text: String): RiddleGame = update { it.copy(text = text) }

    fun withHint(hint: String): RiddleGame = update { it.copy(hint = hint) }

    fun guess(text: String, correct: Boolean): RiddleGame? {
        if (round.state != RiddleRoundState.PLAYING || round.text.isBlank()) return null
        val guesses = round.guesses + text.trim()
        val state = when {
            correct -> RiddleRoundState.SOLVED
            guesses.size >= ATTEMPTS -> RiddleRoundState.MISSED
            else -> RiddleRoundState.PLAYING
        }
        return update { it.copy(guesses = guesses, state = state) }
    }

    fun reveal(): RiddleGame = if (round.state == RiddleRoundState.PLAYING) update { it.copy(state = RiddleRoundState.MISSED) } else this

    fun next(): RiddleGame = if (round.state != RiddleRoundState.PLAYING && index < rounds.lastIndex) copy(index = index + 1) else this

    private fun update(change: (RiddleRound) -> RiddleRound) =
        copy(rounds = rounds.mapIndexed { position, round -> if (position == index) change(round) else round })

    fun encode(): String = JSONObject().put("index", index).put("rounds", JSONArray().apply {
        rounds.forEach { round ->
            put(JSONObject().put("riddle", round.riddle).put("text", round.text).put("guesses", JSONArray(round.guesses))
                .put("hint", round.hint ?: "").put("state", round.state.name))
        }
    }).toString()

    companion object {
        const val ROUNDS = 5
        const val ATTEMPTS = 3
        const val WIN_SOLVES = 3

        fun start(order: List<Int>) = RiddleGame(order.map { RiddleRound(it) })

        fun decode(text: String): RiddleGame {
            val json = JSONObject(text)
            val rounds = json.getJSONArray("rounds")
            return RiddleGame(
                rounds = (0 until rounds.length()).map { position ->
                    val round = rounds.getJSONObject(position)
                    val guesses = round.getJSONArray("guesses")
                    RiddleRound(
                        riddle = round.getInt("riddle"),
                        text = round.optString("text"),
                        guesses = (0 until guesses.length()).map(guesses::getString),
                        hint = round.optString("hint").takeIf(String::isNotBlank),
                        state = RiddleRoundState.valueOf(round.getString("state"))
                    )
                },
                index = json.getInt("index")
            )
        }
    }
}
