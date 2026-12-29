package com.ai.tinymodels.domain.games

import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

enum class LetterMark { ABSENT, PRESENT, CORRECT }

enum class WordStatus { PLAYING, WON, LOST }

/** Help the player asked for: a model-written clue or one revealed letter. */
sealed interface WordHint {
    data class Clue(val text: String) : WordHint
    data class Letter(val position: Int, val letter: Char) : WordHint
}

/** A five-letter word guessing game with six tries. */
data class WordGame(
    val secret: String,
    val guesses: List<String> = emptyList(),
    val hints: List<WordHint> = emptyList(),
    /** Every hint is earned; one that has not been used yet is kept. */
    val bonusHints: Int = 0
) {
    val status: WordStatus
        get() = when {
            secret in guesses -> WordStatus.WON
            guesses.size >= MAX_GUESSES -> WordStatus.LOST
            else -> WordStatus.PLAYING
        }

    val outcome: GameOutcome
        get() = when (status) {
            WordStatus.PLAYING -> GameOutcome.IN_PROGRESS
            WordStatus.WON -> GameOutcome.WIN
            WordStatus.LOST -> GameOutcome.LOSS
        }

    val marks: List<List<LetterMark>> get() = guesses.map { score(secret, it) }

    /** The best mark seen for each guessed letter. */
    val keyboard: Map<Char, LetterMark>
        get() = buildMap {
            guesses.forEach { guess ->
                score(secret, guess).forEachIndexed { index, mark ->
                    val letter = guess[index]
                    val current = this[letter]
                    if (current == null || mark > current) put(letter, mark)
                }
            }
        }

    fun guess(word: String): WordGame? {
        val normalized = word.trim().lowercase()
        if (status != WordStatus.PLAYING || normalized.length != LENGTH || !normalized.all { it in 'a'..'z' }) return null
        if (normalized in guesses) return null
        return copy(guesses = guesses + normalized)
    }

    val hintsLeft: Int get() = (bonusHints - hints.size).coerceAtLeast(0)

    /** Never offered when it could reveal nothing new. */
    val canEarnHint: Boolean
        get() = status == WordStatus.PLAYING && hintsLeft == 0 && nextLetterHint() != null

    /** Games from when some were free have used more than they earned. */
    fun withBonusHint(): WordGame = copy(bonusHints = maxOf(bonusHints, hints.size) + 1)

    fun withHint(hint: WordHint): WordGame = copy(hints = hints + hint)

    /** Reveals the first position that no guess or hint has confirmed yet. */
    fun nextLetterHint(): WordHint.Letter? {
        val known = buildSet {
            guesses.forEach { guess -> guess.indices.filter { guess[it] == secret[it] }.forEach(::add) }
            hints.filterIsInstance<WordHint.Letter>().forEach { add(it.position) }
        }
        return secret.indices.firstOrNull { it !in known }?.let { WordHint.Letter(it, secret[it]) }
    }

    fun encode(): String = JSONObject()
        .put("secret", secret)
        .put("guesses", JSONArray(guesses))
        .put("bonusHints", bonusHints)
        .put("hints", JSONArray().apply {
            hints.forEach { hint ->
                put(when (hint) {
                    is WordHint.Clue -> JSONObject().put("clue", hint.text)
                    is WordHint.Letter -> JSONObject().put("position", hint.position).put("letter", hint.letter.toString())
                })
            }
        }).toString()

    companion object {
        const val LENGTH = 5
        const val MAX_GUESSES = 6

        fun start(secret: String) = WordGame(secret.lowercase())

        /** Wordle-style marks: exact letters first, then remaining letters left to right. */
        fun score(secret: String, guess: String): List<LetterMark> {
            val marks = MutableList(guess.length) { LetterMark.ABSENT }
            val remaining = mutableMapOf<Char, Int>()
            guess.indices.forEach { index ->
                if (secret.getOrNull(index) == guess[index]) marks[index] = LetterMark.CORRECT
                else secret.getOrNull(index)?.let { remaining[it] = (remaining[it] ?: 0) + 1 }
            }
            guess.indices.forEach { index ->
                if (marks[index] == LetterMark.CORRECT) return@forEach
                val left = remaining[guess[index]] ?: 0
                if (left > 0) {
                    marks[index] = LetterMark.PRESENT
                    remaining[guess[index]] = left - 1
                }
            }
            return marks
        }

        fun decode(text: String): WordGame {
            val json = JSONObject(text)
            val guesses = json.getJSONArray("guesses")
            val hints = json.optJSONArray("hints") ?: JSONArray()
            return WordGame(
                secret = json.getString("secret"),
                guesses = (0 until guesses.length()).map(guesses::getString),
                hints = (0 until hints.length()).mapNotNull { index ->
                    val hint = hints.optJSONObject(index) ?: return@mapNotNull null
                    if (hint.has("clue")) WordHint.Clue(hint.getString("clue"))
                    else WordHint.Letter(hint.getInt("position"), hint.getString("letter").single())
                },
                bonusHints = json.optInt("bonusHints")
            )
        }
    }
}

object WordPrompt {
    private val markdown = Regex("[\\x60*_#]")
    private val label = Regex("""^(?:hint|clue)\s*:\s*""", RegexOption.IGNORE_CASE)
    private val sentence = Regex("""[^.!?]+[.!?]+""")

    fun hint(secret: String, previous: List<String>): String = buildString {
        appendLine("We are playing a word guessing game. The secret English word is \"$secret\".")
        appendLine("Write one short clue that helps a player guess it, in one sentence.")
        appendLine("Never write the word itself, its spelling, or a word that contains it.")
        if (previous.isNotEmpty()) appendLine("Give a different clue from these: ${previous.joinToString(" | ")}")
        append("Reply with the clue only.")
    }

    /** A safe clue of at most two sentences, or null when the model gave the word away. */
    fun clean(reply: String, secret: String): String? {
        val text = reply.replace(markdown, "").lineSequence().map(String::trim).filter(String::isNotEmpty)
            .joinToString(" ").replace(label, "").trim().trim('"').trim()
        if (text.isBlank() || text.contains(secret, ignoreCase = true)) return null
        val sentences = sentence.findAll(text).map { it.value.trim() }.toList()
        val clipped = if (sentences.isEmpty()) text else sentences.take(2).joinToString(" ")
        return clipped.take(180).takeIf { it.length >= 4 }
    }
}

/** Common, family-friendly five-letter English words used as secrets. */
object WordList {
    val words: List<String> = """
        about above actor adult after again agent agree ahead alarm album alert alive allow alone along alter amber
        angel angle angry apple apply arena argue arise armor arrow aside asset audio award aware bacon badge baker
        basic basin beach beard beast begin being bench berry birth black blade blame blank blast blend bless blind
        block bloom board boast bonus boost booth brain brave bread break brick bride brief bring broad brown brush
        build bunch burst cabin cable camel candy canoe cargo carry catch cause chain chair chalk charm chart chase
        cheap check cheer chess chest chief child chill choir civic claim class clean clear clerk click cliff climb
        clock close cloud coach coast cocoa color comet coral couch count court cover craft crane crash cream crisp
        crowd crown cubic curve cycle daily dance delta depth diary digit dinner dizzy dough draft drama dream dress
        drift drink drive eager eagle early earth eight elbow elder empty enjoy enter equal error event exact extra
        fable faith false fancy feast fence ferry fiber field flame flash fleet float flock floor flour fluid focus
        force forge forum frame fresh front frost fruit funny giant glass globe glove grace grain grand grape grass
        great green group guard guess guide habit happy harsh heart heavy hello honey horse hotel house human humor
        ideal image index inner input irony issue ivory jelly jewel joint juice kayak knife label laser later
        laugh layer lemon level light limit linen local logic loyal lucky lunar lunch magic major mango maple march
        match medal melon mercy metal meter minor model money month moral motor mount mouse mouth movie music nerve
        never night ninja noble noise north novel nurse ocean offer olive onion opera orbit order organ otter outer
        owner paint panel paper party pasta patch peace peach pearl pedal penny phase phone photo piano pilot pitch
        pizza place plain plane plant plate plaza point polar porch power press price pride prime prize proud pulse
        punch puppy quest quick quiet quilt quota radar radio raise rally ranch range rapid raven reach ready relax
        reply rider ridge right river roast robin robot rocky round route royal rural salad sauce scale scarf scene
        scout shade shape share shark sharp sheep shelf shell shine shirt shore short sight skill sleep slice smile
        smoke snack snake solar solid sound space spark spice spine spoon sport squad stage stair stamp stand start
        steam steel stick stone storm story stove sugar sunny super sweet swing table taste teach thank theme thumb
        tiger toast topic torch total tower track trade trail train treat trend trial tribe truck trust truth tulip
        uncle union unity upper urban usual valid value vapor video vital vivid voice wagon waste watch water whale
        wheat wheel white whole width woman world worth wrist write yacht young youth zebra
    """.trim().split(Regex("\\s+")).filter { it.length == WordGame.LENGTH }.distinct()

    fun pick(random: Random): String = words.random(random)

    /** Fixed order, so everyone gets the same word on the same date and none repeats for over a year. */
    private val calendar by lazy { words.shuffled(Random(CALENDAR_SEED)) }

    fun daily(date: LocalDate): String = calendar[Math.floorMod(date.toEpochDay(), calendar.size)]

    private const val CALENDAR_SEED = 20_261_224
}

/** The saved id of a word-of-the-day game, so opening it again the same day continues it. */
object DailyWord {
    private const val PREFIX = "daily-"

    fun id(date: LocalDate): String = PREFIX + date

    fun date(id: String): LocalDate? = if (!id.startsWith(PREFIX)) null else try {
        LocalDate.parse(id.removePrefix(PREFIX))
    } catch (_: DateTimeParseException) {
        null
    }
}
