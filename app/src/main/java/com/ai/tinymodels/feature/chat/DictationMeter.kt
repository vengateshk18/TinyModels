package com.ai.tinymodels.feature.chat

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin

/**
 * Only display levels survive the callback. NaN denotes an absent RMS callback;
 * an actual 0 dB reading is a valid sample. An empty spectrum means no PCM.
 */
internal data class DictationLevels(val rmsDb: Float = Float.NaN, val spectrum: List<Float> = emptyList())

/** Main-thread RecognitionListener callbacks. Either signal can disappear independently. */
internal class DictationMeter {
    private var spectrumAt: Long? = null
    private var rmsAt: Long? = null
    private var levels = DictationLevels()

    fun onPcm(buffer: ByteArray?, nowMs: Long) {
        if (spectrumAt?.let { nowMs - it < 33 } == true) return // At most ~30 FFTs/s.
        val spectrum = DictationSpectrum.analyze(buffer)
        if (spectrum.isEmpty()) return
        spectrumAt = nowMs
        levels = levels.copy(spectrum = spectrum)
    }

    fun onRms(db: Float, nowMs: Long) {
        if (!db.isFinite()) return
        rmsAt = nowMs
        levels = levels.copy(rmsDb = db)
    }

    fun read(nowMs: Long): DictationLevels {
        if (spectrumAt?.let { nowMs - it >= 250 } == true) {
            spectrumAt = null
            levels = levels.copy(spectrum = emptyList())
        }
        if (rmsAt?.let { nowMs - it >= 250 } == true) {
            rmsAt = null
            levels = levels.copy(rmsDb = Float.NaN)
        }
        return levels
    }

    fun reset() {
        spectrumAt = null
        rmsAt = null
        levels = DictationLevels()
    }
}

/**
 * RecognitionListener.onBufferReceived is optional, mono, signed big-endian PCM16.
 * Its sample rate is unspecified, so show relative bands, never guessed Hz labels.
 * Work stays bounded even when a recognizer sends an entire recording at once.
 */
internal object DictationSpectrum {
    private const val SIZE = 256
    private val cosine = DoubleArray(SIZE / 2) { cos(2 * PI * it / SIZE) }
    private val sine = DoubleArray(SIZE / 2) { -sin(2 * PI * it / SIZE) }
    // Finer resolution near speech fundamentals. Skip DC and include the Nyquist bin.
    private val edges = intArrayOf(
        1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 14, 16, 19, 22, 26, 31, 37, 44, 53, 63, 75, 90, 108, 129
    )

    fun analyze(buffer: ByteArray?): List<Float> {
        if (buffer == null || buffer.size < 128 || buffer.size % 2 != 0) return emptyList()
        val samples = minOf(buffer.size / 2, SIZE)
        val offset = buffer.size - samples * 2
        val real = DoubleArray(SIZE)
        val imag = DoubleArray(SIZE)
        var mean = 0.0
        for (i in 0 until samples) {
            val byte = offset + 2 * i
            val value = (buffer[byte].toInt() shl 8) or (buffer[byte + 1].toInt() and 255)
            real[i] = value / 32768.0
            mean += real[i]
        }
        mean /= samples
        for (i in 0 until samples) {
            val hann = 0.5 - 0.5 * cos(2 * PI * i / (samples - 1))
            real[i] = (real[i] - mean) * hann
        }
        fft(real, imag)

        // Correct for the Hann window's coherent gain, then compress the levels
        // to a useful speech range (-72 to -6 dBFS) without amplifying silence.
        val scale = 4.0 / (samples - 1)
        return List(edges.lastIndex) { band ->
            var peakPower = 0.0
            for (bin in edges[band] until edges[band + 1]) {
                val power = real[bin] * real[bin] + imag[bin] * imag[bin]
                peakPower = maxOf(peakPower, if (bin == SIZE / 2) power / 4 else power)
            }
            val db = 10 * log10((peakPower * scale * scale).coerceAtLeast(1e-12))
            ((db + 72) / 66).coerceIn(0.0, 1.0).toFloat()
        }
    }

    /** In-place radix-2 transform; no per-bin allocations or external audio libraries. */
    private fun fft(real: DoubleArray, imag: DoubleArray) {
        for (i in real.indices) {
            val j = Integer.reverse(i) ushr (Int.SIZE_BITS - SIZE.countTrailingZeroBits())
            if (j > i) {
                val temp = real[i]
                real[i] = real[j]
                real[j] = temp
            }
        }
        var width = 2
        while (width <= SIZE) {
            val half = width / 2
            for (start in real.indices step width) {
                for (k in 0 until half) {
                    val a = start + k
                    val b = a + half
                    val phase = k * (SIZE / width)
                    val re = real[b] * cosine[phase] - imag[b] * sine[phase]
                    val im = real[b] * sine[phase] + imag[b] * cosine[phase]
                    real[b] = real[a] - re
                    imag[b] = imag[a] - im
                    real[a] += re
                    imag[a] += im
                }
            }
            width *= 2
        }
    }
}
