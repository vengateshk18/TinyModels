package com.ai.tinymodels.data.games

import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.common.InferenceError
import com.ai.tinymodels.core.inference.InferenceException
import com.ai.tinymodels.core.inference.ModelContextInspector
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.core.inference.runtime.SessionRequest
import com.ai.tinymodels.domain.games.GameTurnProgress
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.XoModelLoadFailed
import com.ai.tinymodels.domain.games.XoModelMissing
import com.ai.tinymodels.domain.games.XoOpponent
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFilePolicy
import com.ai.tinymodels.domain.model.SamplerSettings
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

class LocalXoOpponent @Inject constructor(
    private val models: ModelRepository,
    private val settings: SettingsRepository,
    private val engine: ModelManager,
    private val dispatchers: DispatcherProvider,
) : XoOpponent {
    override suspend fun retainModelFor(lifetime: Job) {
        if (!GameServerRoute.managed) engine.retainTextWork(lifetime)
    }

    override suspend fun load(model: GameModelFile, onProgress: (Float) -> Unit) {
        withContext(dispatchers.io) {
            if (GameServerRoute.managed) {
                if (!GameServerRoute.canServe) throw XoModelLoadFailed()
                onProgress(1f)
                return@withContext
            }
            val file = resolve(model)
            if (engine.hasLoadedFile(file)) {
                onProgress(1f)
                return@withContext
            }
            val capacity = ModelContextInspector.detectContext(file) ?: ModelManager.DEFAULT_MAX_TOKENS
            val backend = settings.getSettings().defaultBackend
            // The previous opponent's weights must be released before the next load checks free RAM.
            engine.unloadModel()
            val loaded = engine.loadModel(
                modelId = model.modelId,
                modelFile = file,
                backend = backend,
                maxNumTokens = capacity,
                onProgress = { progress, _ -> onProgress(progress) }
            )
            if (loaded is AppResult.Error) throw XoModelLoadFailed()
        }
    }

    override suspend fun respond(model: GameModelFile, prompt: String, analysis: Boolean): String =
        reply(model, prompt, analysis, 420)

    override suspend fun generate(model: GameModelFile, prompt: String, maxChars: Int): String =
        reply(model, prompt, analysis = true, textLimit = maxChars)

    private suspend fun reply(model: GameModelFile, prompt: String, analysis: Boolean, textLimit: Int): String =
        withContext(dispatchers.io) {
            val progress = coroutineContext[GameTurnProgress]
            // Wait outside the generation timeout. Use the actual model selected at dequeue.
            GameServerRoute.turn(progress?.onQueued ?: {}) { server ->
                val file = server?.file ?: resolve(model)
                try {
                    generate(server?.model ?: model, file, prompt, analysis, textLimit)
                } catch (failure: InferenceException) {
                    if (failure.inferenceError == InferenceError.NoModelLoaded) throw XoModelLoadFailed()
                    throw failure
                }
            }
        }

    private suspend fun generate(
        model: GameModelFile,
        file: File,
        prompt: String,
        analysis: Boolean,
        textLimit: Int = 420
    ): String {
        val contextSize = minOf(engine.activeMaxNumTokens ?: GAME_CONTEXT, GAME_CONTEXT)
        val replyLimit = if (analysis) textLimit else 1_600
        return withTimeoutOrNull(if (analysis) 40_000L else 25_000L) {
            engine.withSession(
                request = SessionRequest(
                    maxContextTokens = contextSize,
                    systemInstruction = if (analysis) null else "Follow the reply format exactly. Keep the Why line to one short sentence.",
                    sampler = SamplerSettings(temperature = if (analysis) 0.3 else 0.1),
                    modelName = model.modelId
                ),
                expectedModelFile = file
            ) { session ->
                var reply = ""
                session.send(prompt).takeWhile { chunk ->
                    reply = chunk.answer
                    reply.length < replyLimit
                }.collect {}
                if (analysis) reply.take(replyLimit).trim()
                else if (reply.length < replyLimit) reply.trim() else ""
            }
        } ?: throw IllegalStateException("Local XO inference timed out")
    }

    private suspend fun resolve(model: GameModelFile): File {
        val record = models.getModelFile(model.modelId, model.fileName) ?: throw XoModelMissing()
        if (record.status != FileDownloadStatus.DOWNLOADED ||
            !ModelFilePolicy.isRunnable(record.fileName) || record.fileName.isVisionProjectorFile()
        ) {
            throw XoModelMissing()
        }
        val directory = record.localPath ?: models.getDownloadedModel(model.modelId)?.localPath ?: throw XoModelMissing()
        return File(directory, record.fileName.substringAfterLast('/')).takeIf { it.isFile }
            ?: throw XoModelMissing()
    }

    private companion object {
        const val GAME_CONTEXT = 1024
    }
}
