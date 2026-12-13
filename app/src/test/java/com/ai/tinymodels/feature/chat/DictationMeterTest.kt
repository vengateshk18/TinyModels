package com.ai.tinymodels.feature.chat

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DictationMeterTest {
    private fun bands(bytes: ByteArray) = DictationSpectrum.analyze(bytes)

    @Test fun recognizerPcmSeparatesLowAndHighTones() {
        val low = bands(tone(4))
        val high = bands(tone(64))
        assertEquals(24, low.size)
        assertEquals(24, high.size)
        assertEquals(3, low.indices.maxBy { low[it] })
        assertEquals(20, high.indices.maxBy { high[it] })
        assertTrue((low + high).all { it in 0f..1f })
        assertTrue(low[3] > 0.8f && high[20] > 0.8f)
        assertTrue(low[20] < 0.02f && high[3] < 0.02f)
    }

    @Test fun silenceAndConstantDcProduceNoMovement() {
        assertEquals(List(24) { 0f }, bands(ByteArray(512)))
        assertEquals(List(24) { 0f }, bands(ByteArray(512) { 35 }))
    }

    @Test fun shortAndLongCallbacksUseRealSamplesAndKeepVolumeDifferences() {
        val quiet = bands(tone(8, amplitude = 800, samples = 160))
        val loud = bands(tone(8, amplitude = 16000, samples = 160))
        assertTrue(loud[7] > quiet[7])
        assertEquals(bands(tone(12)), bands(tone(4) + tone(12)))
    }

    @Test fun malformedOrUnavailableAudioFallsBackRatherThanInventingBands() {
        assertTrue(DictationSpectrum.analyze(null).isEmpty())
        assertTrue(bands(ByteArray(513)).isEmpty())
        assertTrue(bands(ByteArray(8)).isEmpty())
        assertTrue(bands(ByteArray(0)).isEmpty())
    }

    @Test fun frequencyAndRmsAgeIndependentlyAndResetBetweenSessions() {
        val meter = DictationMeter()
        assertTrue(meter.read(0).rmsDb.isNaN())
        assertEquals(DictationLevels(), meter.read(0))
        meter.onPcm(tone(4), 5)
        assertEquals(24, meter.read(10).spectrum.size)
        meter.onPcm(tone(64), 8)
        assertEquals(3, meter.read(12).spectrum.indices.maxBy { meter.read(12).spectrum[it] })
        meter.onRms(7f, 240)
        assertEquals(DictationLevels(rmsDb = 7f), meter.read(330))
        assertTrue(meter.read(600).rmsDb.isNaN())
        assertEquals(DictationLevels(), meter.read(600))
        meter.onRms(Float.NaN, 610)
        assertEquals(DictationLevels(), meter.read(610))
        meter.onPcm(tone(4), 620)
        meter.onRms(6f, 630)
        meter.reset()
        assertEquals(DictationLevels(), meter.read(640))
    }

    private fun tone(bin: Int, amplitude: Int = 16_000, samples: Int = 256): ByteArray {
        val result = ByteArray(samples * 2)
        repeat(samples) { i ->
            val sample = (amplitude * sin(2 * PI * bin * i / 256.0)).toInt()
            result[i * 2] = (sample shr 8).toByte()
            result[i * 2 + 1] = sample.toByte()
        }
        return result
    }
}
