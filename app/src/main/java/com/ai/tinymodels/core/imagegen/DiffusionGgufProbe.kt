package com.ai.tinymodels.core.imagegen

import java.io.InputStream
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/**
 * A prefix-only routing hint, never an integrity check. Some validated image GGUFs have no
 * metadata: the tensor names are then the only content signal before the checkpoint weights.
 */
internal object DiffusionGgufProbe {
    private const val MAGIC = 0x46554747
    internal const val MAX_PREFIX_BYTES = 64 * 1024
    private const val MAX_ENTRIES = 512
    private const val MAX_LABEL_BYTES = 512
    private val imageArchitectures = setOf(
        "stable-diffusion", "stable_diffusion", "sd", "sd1", "sd2", "sd3", "sdxl", "sdxs",
        "flux", "flux1", "flux2", "z_image", "z-image", "qwen_image", "qwen-image",
        "hidream", "hidream_i1", "wan", "wan2", "anima", "chroma", "pixart", "auraflow",
    )
    private val textArchitectures = setOf(
        "llama", "gpt2", "mistral", "gemma", "gemma2", "gemma3", "gemma3n", "gemma4",
        "qwen", "qwen2", "qwen2moe", "qwen3", "qwen3moe", "qwen3next", "qwen3vl", "phi2",
        "phi3", "phimoe", "falcon", "deepseek", "deepseek2", "lfm2", "lfm3", "gpt-oss",
    )
    private val diffusionTensorPrefixes = listOf("model.diffusion_model.", "diffusion_model.", "first_stage_model.")

    enum class Kind { NOT_GGUF, AMBIGUOUS_GGUF, CHAT_GGUF, DIFFUSION_GGUF }

    fun sniff(source: InputStream, checkCancelled: () -> Unit = {}): Kind {
        val bytes = ByteArray(MAX_PREFIX_BYTES)
        var size = 0
        while (size < bytes.size) {
            checkCancelled()
            val read = source.read(bytes, size, bytes.size - size)
            if (read <= 0) break
            size += read
        }
        val buffer = ByteBuffer.wrap(bytes, 0, size).order(ByteOrder.LITTLE_ENDIAN)
        if (buffer.remaining() < Int.SIZE_BYTES || buffer.int != MAGIC) return Kind.NOT_GGUF
        return sniffGguf(buffer)
    }

    private fun sniffGguf(buffer: ByteBuffer): Kind {
        var hint = Kind.AMBIGUOUS_GGUF
        try {
            val reader = PrefixReader(buffer)
            if (buffer.int !in 2..3) return hint
            val tensorCount = buffer.long
            val entryCount = buffer.long
            if (tensorCount < 0 || entryCount !in 0L..MAX_ENTRIES.toLong()) return hint

            repeat(entryCount.toInt()) {
                val key = reader.label()
                val type = buffer.int
                if (key == "general.architecture" && type == 8) {
                    val architecture = reader.label()?.lowercase(Locale.ROOT)
                    when (architecture) {
                        in imageArchitectures -> return Kind.DIFFUSION_GGUF
                        in textArchitectures -> hint = Kind.CHAT_GGUF
                    }
                } else reader.skipValue(type)
            }

            var hasDoubleBlocks = false
            var hasImageInput = false
            repeat(minOf(tensorCount, MAX_ENTRIES.toLong()).toInt()) {
                val tensor = reader.label().orEmpty()
                if (diffusionTensorPrefixes.any(tensor::startsWith)) return Kind.DIFFUSION_GGUF
                hasDoubleBlocks = hasDoubleBlocks || tensor.startsWith("double_blocks.")
                hasImageInput = hasImageInput || tensor.startsWith("img_in.")
                if (hasDoubleBlocks && hasImageInput) return Kind.DIFFUSION_GGUF
                val dimensions = buffer.int
                if (dimensions !in 1..4) return hint
                reader.skip(8L * dimensions + 4 + 8) // dimension sizes, tensor type, byte offset
            }
        } catch (_: BufferUnderflowException) {
            // A bounded prefix can end part-way through large, valid metadata.
        } catch (_: IllegalArgumentException) {
            // Unknown/malformed structure is not evidence of a diffusion model.
        }
        return hint
    }

    private class PrefixReader(private val bytes: ByteBuffer) {
        fun label(): String? {
            val length = bytes.long
            if (length !in 0L..MAX_LABEL_BYTES.toLong()) {
                skip(length)
                return null
            }
            if (length > bytes.remaining()) throw BufferUnderflowException()
            val encoded = ByteArray(length.toInt())
            bytes.get(encoded)
            return encoded.toString(Charsets.UTF_8)
        }

        fun skipValue(type: Int) {
            when (type) {
                8 -> skip(bytes.long)
                9 -> {
                    val elementType = bytes.int
                    val count = bytes.long
                    val width = width(elementType)
                    when {
                        count < 0 -> throw IllegalArgumentException()
                        width != null -> {
                            if (count > bytes.remaining() / width) throw BufferUnderflowException()
                            skip(count * width)
                        }
                        elementType == 8 -> {
                            if (count > bytes.remaining() / Long.SIZE_BYTES) throw BufferUnderflowException()
                            repeat(count.toInt()) { skip(bytes.long) }
                        }
                        else -> throw IllegalArgumentException()
                    }
                }
                else -> skip(width(type)?.toLong() ?: throw IllegalArgumentException())
            }
        }

        fun skip(count: Long) {
            if (count < 0) throw IllegalArgumentException()
            if (count > bytes.remaining()) throw BufferUnderflowException()
            bytes.position(bytes.position() + count.toInt())
        }

        private fun width(type: Int): Int? = when (type) {
            0, 1, 7 -> 1
            2, 3 -> 2
            4, 5, 6 -> 4
            10, 11, 12 -> 8
            else -> null
        }
    }
}
