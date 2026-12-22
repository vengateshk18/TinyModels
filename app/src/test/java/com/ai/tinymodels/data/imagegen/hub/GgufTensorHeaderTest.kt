package com.ai.tinymodels.data.imagegen.hub

import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GgufTensorHeaderTest {
    @Test fun extractsTensorShapeWithoutReadingPayload() {
        val header = header()
        assertEquals(listOf(GgufTensor("attn2.to_k.weight", listOf(768L, 320L))), GgufTensorHeader.read(header))
        assertThrows(BufferUnderflowException::class.java) { GgufTensorHeader.read(header.copyOf(header.size - 1)) }
    }

    @Test fun malformedOrHugeTensorTableIsNotAccepted() {
        assertThrows(IllegalArgumentException::class.java) {
            GgufTensorHeader.read(ByteBuffer.wrap(header()).order(ByteOrder.LITTLE_ENDIAN).putLong(8, Long.MAX_VALUE).array())
        }
    }

    private fun header(): ByteArray {
        val b = ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN)
        val name = "attn2.to_k.weight".encodeToByteArray()
        b.putInt(0x46554747).putInt(3).putLong(1).putLong(0)
        b.putLong(name.size.toLong()).put(name).putInt(2).putLong(768).putLong(320).putInt(0).putLong(0)
        return b.array().copyOf(b.position())
    }
}
