package com.ai.tinymodels.data.games

import com.ai.tinymodels.core.inference.scoring.TokenScorer
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.XoModelLoadFailed
import com.ai.tinymodels.domain.games.XoModelMissing
import com.ai.tinymodels.domain.games.XoOpponent
import com.ai.tinymodels.domain.games.chess.ChessMind
import com.ai.tinymodels.domain.games.chess.ChessModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Plays chess with the chess model, or with any chat model like the other games do. The chess model is
 * only in memory while a game that uses it is open: the last game that leaves frees it.
 */
class ChessOpponent(
    private val texts: XoOpponent,
    private val installed: () -> Boolean,
    /** Makes room before loading; does nothing while the App Server needs its model. */
    private val freeTextModel: suspend () -> Unit,
    private val scope: CoroutineScope,
    private val open: suspend () -> TokenScorer
) : XoOpponent, ChessMind {
    private val mutex = Mutex()
    private val games = mutableSetOf<Job>()
    private var scorer: TokenScorer? = null
    /** Kept until a game loads a model: only then it is known which kind it needs. */
    private var waiting: Job? = null

    internal val isLoaded: Boolean get() = scorer != null

    override suspend fun retainModelFor(lifetime: Job) { waiting = lifetime }

    override suspend fun load(model: GameModelFile, onProgress: (Float) -> Unit) {
        val lifetime = waiting
        if (model != ChessModel.FILE) {
            lifetime?.let { texts.retainModelFor(it) }
            texts.load(model, onProgress)
            return
        }
        if (!installed()) throw XoModelMissing()
        mutex.withLock {
            if (scorer == null) {
                freeTextModel()
                onProgress(.5f)
                scorer = try {
                    open()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    throw XoModelLoadFailed()
                }
            }
            if (lifetime != null && games.add(lifetime)) scope.launch {
                lifetime.join()
                mutex.withLock {
                    games -= lifetime
                    if (games.isEmpty()) {
                        scorer?.close()
                        scorer = null
                    }
                }
            }
        }
        onProgress(1f)
    }

    override suspend fun read(rows: List<IntArray>, wanted: IntArray): List<FloatArray> =
        mutex.withLock { (scorer ?: throw XoModelLoadFailed()).read(rows, wanted) }

    override suspend fun respond(model: GameModelFile, prompt: String, analysis: Boolean): String = texts.respond(model, prompt, analysis)

    override suspend fun generate(model: GameModelFile, prompt: String, maxChars: Int): String = texts.generate(model, prompt, maxChars)
}
