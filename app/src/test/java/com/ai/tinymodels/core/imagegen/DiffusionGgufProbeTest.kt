package com.ai.tinymodels.core.imagegen

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class DiffusionGgufProbeTest {
    @Test fun knownDiffusionArchitectureSignalsAnImageButChatDoesNot() {
        assertEquals(DiffusionGgufProbe.Kind.DIFFUSION_GGUF, sniff(gguf("flux")))
        assertEquals(DiffusionGgufProbe.Kind.CHAT_GGUF, sniff(gguf("gemma3")))
        assertEquals(DiffusionGgufProbe.Kind.AMBIGUOUS_GGUF, sniff(gguf("clip")))
    }

    @Test fun metadataFreeDiffusionTensorTableIsRecognizedWithoutTheFileName() {
        assertEquals(DiffusionGgufProbe.Kind.DIFFUSION_GGUF,
            sniff(gguf(tensors = listOf("cond_stage_model.transformer.example", "model.diffusion_model.input_blocks.0.0.weight"))))
        assertEquals(DiffusionGgufProbe.Kind.DIFFUSION_GGUF,
            sniff(gguf(tensors = listOf("img_in.weight", "double_blocks.0.img_attn.qkv.weight"))))
        assertEquals(DiffusionGgufProbe.Kind.AMBIGUOUS_GGUF,
            sniff(gguf(tensors = listOf("img_in.weight", "blk.0.attn_q.weight"))))
    }

    @Test fun partialAndHostileHeadersDontGuessAnImage() {
        assertEquals(DiffusionGgufProbe.Kind.NOT_GGUF, sniff("not a model".toByteArray()))
        assertEquals(DiffusionGgufProbe.Kind.AMBIGUOUS_GGUF, sniff("GGUF".toByteArray()))
        assertEquals(DiffusionGgufProbe.Kind.AMBIGUOUS_GGUF, sniff(gguf("flux").copyOf(26)))
        val multiple = gguf("gemma3")
        ByteBuffer.wrap(multiple).order(ByteOrder.LITTLE_ENDIAN).putLong(16, Long.MAX_VALUE)
        assertEquals(DiffusionGgufProbe.Kind.AMBIGUOUS_GGUF, sniff(multiple))
    }

    @Test fun prefixReadIsBoundedAndPreservesCancellation() {
        val header = gguf("gemma3")
        var total = 0
        val stream = object : InputStream() {
            override fun read() = error("Bulk reads only")
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                for (i in 0 until length) buffer[offset + i] = header.getOrElse(total + i) { 0 }
                total += length
                return length
            }
        }
        assertEquals(DiffusionGgufProbe.Kind.CHAT_GGUF, DiffusionGgufProbe.sniff(stream))
        assertEquals(DiffusionGgufProbe.MAX_PREFIX_BYTES, total)
        val interruption = java.util.concurrent.CancellationException()
        val failure = runCatching { DiffusionGgufProbe.sniff(stream) { throw interruption } }.exceptionOrNull()
        assertSame(interruption, failure)
        assertEquals(DiffusionGgufProbe.MAX_PREFIX_BYTES, total)
    }

    private fun sniff(data: ByteArray) = DiffusionGgufProbe.sniff(ByteArrayInputStream(data))

    private fun gguf(architecture: String? = null, tensors: List<String> = emptyList()): ByteArray =
        ByteArrayOutputStream().apply {
            write("GGUF".toByteArray())
            int(3)
            long(tensors.size.toLong())
            long(if (architecture == null) 0L else 1L)
            if (architecture != null) {
                label("general.architecture")
                int(8)
                label(architecture)
            }
            for (name in tensors) {
                label(name)
                int(1)
                long(8)
                int(0)
                long(0)
            }
        }.toByteArray()

    private fun ByteArrayOutputStream.int(value: Int) {
        write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array())
    }

    private fun ByteArrayOutputStream.long(value: Long) {
        write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(value).array())
    }

    private fun ByteArrayOutputStream.label(value: String) {
        val encoded = value.toByteArray()
        long(encoded.size.toLong())
        write(encoded)
    }
}
