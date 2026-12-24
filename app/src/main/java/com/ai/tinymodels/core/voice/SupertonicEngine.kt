package com.ai.tinymodels.core.voice

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.io.IOException
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.Random
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Supertonic 3: four small networks that turn text into speech on the CPU. The first says how long the
 * text takes, the second reads it, the third shapes sound out of noise and the last makes it audible.
 */
internal class SupertonicEngine private constructor(
    private val environment: OrtEnvironment,
    private val sessions: List<OrtSession>,
    private val styles: VoiceStyles,
    private val letters: VoiceLetters
) : VoiceEngine {
    private val random = Random()

    override suspend fun speak(text: String, language: String, speaker: Int, speed: Float): FloatArray {
        val parts = VoiceText.pieces(text, VoiceText.limit(language)).mapNotNull { VoiceText.prepare(it, language) }
        val spoken = mutableListOf<FloatArray>()
        for (part in parts) {
            currentCoroutineContext().ensureActive()
            if (spoken.isNotEmpty()) spoken += FloatArray((VoiceEngine.SAMPLE_RATE * PAUSE_SECONDS).toInt())
            spoken += say(part, speaker.coerceIn(0, styles.count - 1), speed)
        }
        val all = FloatArray(spoken.sumOf { it.size })
        spoken.fold(0) { at, samples -> samples.copyInto(all, at); at + samples.size }
        return all
    }

    private suspend fun say(text: String, speaker: Int, speed: Float): FloatArray {
        val ids = letters.ids(text)
        val length = ids.size.toLong()
        val open = mutableListOf<AutoCloseable>()
        fun floats(data: FloatArray, vararg shape: Long) =
            OnnxTensor.createTensor(environment, FloatBuffer.wrap(data), shape).also { open += it }
        try {
            val textIds = OnnxTensor.createTensor(environment, LongBuffer.wrap(ids), longArrayOf(1, length)).also { open += it }
            val textMask = floats(FloatArray(ids.size) { 1f }, 1, 1, length)
            val style = floats(styles.speech(speaker), 1, 50, 256)
            val seconds = run(0, mapOf("text_ids" to textIds, "style_dp" to floats(styles.duration(speaker), 1, 8, 16), "text_mask" to textMask))
                .also { open += it }.floats()[0] / (speed * NATURAL_SPEED)
            if (!seconds.isFinite() || seconds <= 0f) throw IOException("The voice gave no length")
            val samples = (seconds.coerceAtLeast(.1f) * VoiceEngine.SAMPLE_RATE).toInt()
            val frames = ((samples + FRAME - 1) / FRAME).coerceAtMost(MAX_FRAMES)
            val read = run(1, mapOf("text_ids" to textIds, "style_ttl" to style, "text_mask" to textMask)).also { open += it }[0] as OnnxTensor
            val soundMask = floats(FloatArray(frames) { 1f }, 1, 1, frames.toLong())
            val total = floats(floatArrayOf(STEPS.toFloat()), 1)
            var sound = FloatArray(CHANNELS * frames) { random.nextGaussian().toFloat() }
            for (step in 0 until STEPS) {
                currentCoroutineContext().ensureActive()
                // Each step's tensors go away at once; the sound is carried on as plain numbers.
                OnnxTensor.createTensor(environment, FloatBuffer.wrap(sound), longArrayOf(1, CHANNELS.toLong(), frames.toLong())).use { noisy ->
                    OnnxTensor.createTensor(environment, FloatBuffer.wrap(floatArrayOf(step.toFloat())), longArrayOf(1)).use { current ->
                        sound = run(2, mapOf(
                            "noisy_latent" to noisy, "text_emb" to read, "style_ttl" to style, "latent_mask" to soundMask,
                            "text_mask" to textMask, "current_step" to current, "total_step" to total
                        )).use { it.floats() }
                    }
                }
            }
            val wave = run(3, mapOf("latent" to floats(sound, 1, CHANNELS.toLong(), frames.toLong()))).use { it.floats() }
            return wave.copyOf(minOf(samples, wave.size))
        } finally {
            open.asReversed().forEach { it.close() }
        }
    }

    private fun run(network: Int, inputs: Map<String, OnnxTensor>): OrtSession.Result = sessions[network].run(inputs)

    private fun OrtSession.Result.floats(): FloatArray {
        val buffer = (this[0] as OnnxTensor).floatBuffer
        return FloatArray(buffer.remaining()).also(buffer::get)
    }

    override fun close() = sessions.forEach { it.close() }

    companion object {
        /** In the order the networks run. */
        val NETWORKS = listOf("duration_predictor.int8.onnx", "text_encoder.int8.onnx", "vector_estimator.int8.onnx", "vocoder.int8.onnx")
        const val STYLES = "voice.bin"
        const val LETTERS = "unicode_indexer.bin"

        private const val FRAME = 512 * 6
        private const val CHANNELS = 24 * 6
        private const val MAX_FRAMES = 10_000
        /** Five rounds sound nearly as good as eight and start talking sooner. */
        private const val STEPS = 5
        /** The speed the makers recommend as normal. */
        private const val NATURAL_SPEED = 1.05f
        private const val PAUSE_SECONDS = .3f

        fun open(file: (String) -> File): SupertonicEngine {
            val styles = VoiceStyles.read(file(STYLES).readBytes())
            val letters = VoiceLetters.read(file(LETTERS).readBytes())
            val environment = OrtEnvironment.getEnvironment()
            val opened = mutableListOf<OrtSession>()
            try {
                OrtSession.SessionOptions().use { options ->
                    // A reply is usually still being written, so some cores stay free for it.
                    options.setIntraOpNumThreads((Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4))
                    options.setInterOpNumThreads(1)
                    options.setCPUArenaAllocator(false)
                    NETWORKS.forEach { opened += environment.createSession(file(it).path, options) }
                }
                return SupertonicEngine(environment, opened, styles, letters)
            } catch (failure: Throwable) {
                opened.forEach { it.close() }
                throw failure
            }
        }
    }
}
