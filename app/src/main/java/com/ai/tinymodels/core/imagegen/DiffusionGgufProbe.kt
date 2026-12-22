package com.ai.tinymodels.core.imagegen

import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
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
    // Decoder architectures used by the supported app families, cross-checked against
    // architecture names in the bundled llama.cpp runtime. Do not admit unknown names.
    private val textArchitectures = setOf(
        "llama", "gpt2", "mistral", "gemma", "gemma2", "gemma3", "gemma3n", "gemma4",
        "qwen", "qwen2", "qwen2moe", "qwen3", "qwen3moe", "qwen3next", "qwen3vl", "phi2",
        "phi3", "phimoe", "falcon", "deepseek", "deepseek2", "lfm2", "lfm3", "gpt-oss",
        "llama4", "mistral3", "smollm3", "lfm2moe", "qwen2vl", "qwen35", "qwen35moe",
        "qwen3vlmoe", "deepseek3", "falcon3", "falcon-h1", "olmo", "olmo2", "olmoe",
        "gptj", "gptneox", "baichuan", "bloom", "chatglm", "chameleon", "command-r",
        "cohere2", "dbrx", "exaone", "exaone-moe", "exaone4", "granite", "granitehybrid",
        "granitemoe", "hunyuan-dense", "hunyuan-moe", "internlm2", "jais", "jais2",
        "jamba", "mamba", "mamba2", "minicpm", "minicpm3", "nemotron", "nemotron_h",
        "nemotron_h_moe", "nemotron_v2_vl", "plamo", "plamo2", "plamo3", "refact",
        "rwkv6", "rwkv6qwen2", "rwkv7", "seed_oss", "solar-open", "stablelm", "stablelm2",
        "starcoder", "starcoder2", "xverse", "arctic", "mpt", "smollm", "olmo3",
        "nemotron-h", "lfm2-vl", "qwen3_5", "qwen3_5_moe",
        // Also in the bundled libgguf_lib.so architecture table (checked 2026-12-22).
        // Text-diffusion decoders (dream, llada) stay out: chat generation can't drive them.
        "deci", "grok", "codeshell", "orion", "openelm", "glm4", "glm4moe", "glm-dsa",
        "bitnet", "arwkv7", "plm", "bailingmoe", "bailingmoe2", "dots1", "arcee", "afmoe",
        "ernie4_5", "ernie4_5-moe", "smallthinker", "grovemoe", "apertus", "minimax-m2",
        "cogvlm", "mimo2", "kimi-linear", "step35",
    )
    private val diffusionTensorPrefixes = listOf("model.diffusion_model.", "diffusion_model.", "first_stage_model.")

    enum class Kind { NOT_GGUF, AMBIGUOUS_GGUF, CHAT_GGUF, DIFFUSION_GGUF }

    fun architectureKind(architecture: String?): Kind =
        when (architecture?.trim()?.lowercase(Locale.ROOT)) {
            in imageArchitectures -> Kind.DIFFUSION_GGUF
            in textArchitectures -> Kind.CHAT_GGUF
            else -> Kind.AMBIGUOUS_GGUF
        }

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

    /**
     * Positive verification for staged downloads. The short prefix used for SAF and legacy
     * hints can end inside a large tokenizer entry. Here we seek past values without
     * reading model weights, and require real chat tensor metadata or a CLIP companion.
     */
    fun hasExpectedDownloadRole(file: File, projector: Boolean, checkCancelled: () -> Unit = {}): Boolean =
        try {
            RandomAccessFile(file, "r").use { input ->
                val reader = StagedHeaderReader(input, checkCancelled)
                if (reader.int() != MAGIC || reader.int() !in 2..3) return false
                val tensors = reader.long()
                val entries = reader.long()
                if (tensors !in 1L..MAX_STAGED_TENSORS || entries !in 1L..MAX_ENTRIES.toLong()) return false
                var architecture: String? = null
                repeat(entries.toInt()) {
                    checkCancelled()
                    val key = reader.label()
                    val type = reader.int()
                    if (key == "general.architecture") {
                        if (architecture != null || type != 8) return false
                        architecture = reader.label() ?: return false
                    } else {
                        reader.skipValue(type)
                    }
                }
                val architectureName = architecture ?: return false
                if (projector && architectureName != "clip") return false
                if (!projector && architectureKind(architectureName) != Kind.CHAT_GGUF) return false

                var hasTextEmbedding = false
                var hasDoubleBlocks = false
                var hasImageInput = false
                repeat(tensors.toInt()) {
                    checkCancelled()
                    val tensor = reader.label() ?: return false
                    if (diffusionTensorPrefixes.any(tensor::startsWith)) return false
                    hasDoubleBlocks = hasDoubleBlocks || tensor.startsWith("double_blocks.")
                    hasImageInput = hasImageInput || tensor.startsWith("img_in.")
                    if (hasDoubleBlocks && hasImageInput) return false
                    hasTextEmbedding = hasTextEmbedding || tensor in textEmbeddingTensors
                    val dimensions = reader.int()
                    if (dimensions !in 1..4) return false
                    reader.skip(8L * dimensions + 4 + 8)
                }
                projector || hasTextEmbedding
            }
        } catch (_: java.io.IOException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }

    private const val MAX_STAGED_HEADER_BYTES = 128L * 1024 * 1024
    private const val MAX_STAGED_TENSORS = 65_536L
    private const val MAX_STRING_ARRAY_ITEMS = 524_288L
    private val textEmbeddingTensors = setOf("token_embd.weight", "tok_embeddings.weight", "model.embed_tokens.weight")

    private class StagedHeaderReader(
        private val file: RandomAccessFile,
        private val checkCancelled: () -> Unit,
    ) {
        private val limit = minOf(file.length(), MAX_STAGED_HEADER_BYTES)
        private var stringArrayItems = 0L

        fun int(): Int {
            requireAvailable(Int.SIZE_BYTES.toLong())
            return Integer.reverseBytes(file.readInt())
        }
        fun long(): Long {
            requireAvailable(Long.SIZE_BYTES.toLong())
            return java.lang.Long.reverseBytes(file.readLong())
        }

        fun label(): String? {
            val length = long()
            if (length !in 0L..MAX_LABEL_BYTES.toLong()) {
                skip(length)
                return null
            }
            requireAvailable(length)
            return ByteArray(length.toInt()).also { file.readFully(it) }.toString(Charsets.UTF_8)
        }

        fun skipValue(type: Int) {
            when (type) {
                8 -> skip(long())
                9 -> {
                    val elementType = int()
                    val count = long()
                    val width = typeWidth(elementType)
                    when {
                        count < 0 -> throw IllegalArgumentException()
                        width != null -> {
                            require(count <= limit / width)
                            skip(count * width)
                        }
                        elementType == 8 -> {
                            require(count <= MAX_STRING_ARRAY_ITEMS - stringArrayItems)
                            stringArrayItems += count
                            repeat(count.toInt()) { index ->
                                if (index % 1024 == 0) checkCancelled()
                                skip(long())
                            }
                        }
                        else -> throw IllegalArgumentException()
                    }
                }
                else -> skip(typeWidth(type)?.toLong() ?: throw IllegalArgumentException())
            }
        }

        fun skip(count: Long) {
            requireAvailable(count)
            file.seek(file.filePointer + count)
        }

        private fun requireAvailable(count: Long) {
            require(count >= 0 && count <= limit - file.filePointer)
        }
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
                    when (architectureKind(reader.label())) {
                        Kind.DIFFUSION_GGUF -> return Kind.DIFFUSION_GGUF
                        Kind.CHAT_GGUF -> hint = Kind.CHAT_GGUF
                        else -> Unit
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
                    val width = typeWidth(elementType)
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
                else -> skip(typeWidth(type)?.toLong() ?: throw IllegalArgumentException())
            }
        }

        fun skip(count: Long) {
            if (count < 0) throw IllegalArgumentException()
            if (count > bytes.remaining()) throw BufferUnderflowException()
            bytes.position(bytes.position() + count.toInt())
        }

    }

    private fun typeWidth(type: Int): Int? = when (type) {
        0, 1, 7 -> 1
        2, 3 -> 2
        4, 5, 6 -> 4
        10, 11, 12 -> 8
        else -> null
    }
}
