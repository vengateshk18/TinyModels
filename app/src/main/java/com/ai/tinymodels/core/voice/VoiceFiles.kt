package com.ai.tinymodels.core.voice

import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** How every voice sounds ([speech]) and how fast it talks ([duration]). */
internal class VoiceStyles private constructor(private val data: ByteBuffer, val count: Int) {
    fun speech(speaker: Int): FloatArray = floats(HEADER + speaker * SPEECH * 4, SPEECH)
    fun duration(speaker: Int): FloatArray = floats(HEADER + count * SPEECH * 4 + speaker * DURATION * 4, DURATION)

    private fun floats(offset: Int, size: Int) = FloatArray(size) { data.getFloat(offset + it * 4) }

    companion object {
        private const val HEADER = 48
        private const val SPEECH = 50 * 256
        private const val DURATION = 8 * 16

        fun read(bytes: ByteArray): VoiceStyles {
            val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            if (bytes.size < HEADER) throw IOException("Voice file is too short")
            val header = List(6) { data.getLong(it * 8) }
            val count = header[0]
            if (count !in 1..100 || header != listOf(count, 50L, 256L, count, 8L, 16L) ||
                bytes.size.toLong() != HEADER + count * (SPEECH + DURATION) * 4
            ) throw IOException("Unexpected voice file")
            return VoiceStyles(data, count.toInt())
        }
    }
}

/** The number the model knows each character by. */
internal class VoiceLetters private constructor(private val table: ByteBuffer) {
    /** An unknown character stays as -1, which the model reads as "unknown". Ones outside the table are left out. */
    fun ids(text: String): LongArray =
        text.filterNot(Char::isSurrogate).map { table.getInt(it.code * 4).toLong() }.toLongArray()

    companion object {
        fun read(bytes: ByteArray): VoiceLetters {
            if (bytes.size != 65_536 * 4) throw IOException("Unexpected letter table")
            return VoiceLetters(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN))
        }
    }
}

/** 16-bit mono WAV, which every player understands. */
internal fun writeWav(samples: FloatArray, rate: Int, out: OutputStream) {
    val size = samples.size * 2
    val bytes = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
    bytes.put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray()).putInt(16)
        .putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        .put("data".toByteArray()).putInt(size)
    for (sample in samples) bytes.putShort((sample.coerceIn(-1f, 1f) * Short.MAX_VALUE).roundToInt().toShort())
    out.write(bytes.array())
}
