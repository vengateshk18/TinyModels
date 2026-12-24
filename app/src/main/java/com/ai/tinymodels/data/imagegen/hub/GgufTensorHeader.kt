package com.ai.tinymodels.data.imagegen.hub

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class GgufTensor(val name: String, val shape: List<Long>)

internal object GgufTensorHeader {
    fun read(bytes: ByteArray): List<GgufTensor> {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        fun skip(n: Long) {
            require(n >= 0)
            if (n > b.remaining()) throw java.nio.BufferUnderflowException()
            b.position(b.position() + n.toInt())
        }
        fun label(max: Int): String {
            val n = b.long
            require(n in 1L..max.toLong())
            if (n > b.remaining()) throw java.nio.BufferUnderflowException()
            return ByteArray(n.toInt()).also { b.get(it) }.decodeToString()
        }
        fun width(t: Int): Int = when (t) {
            0,1,7 -> 1
            2,3 -> 2
            4,5,6 -> 4
            10,11,12 -> 8
            else -> throw IllegalArgumentException("Unsupported GGUF value")
        }
        require(b.int == 0x46554747 && b.int in 2..3)
        val tensors = b.long
        val entries = b.long
        require(tensors in 1..8192 && entries in 0..2048)
        var strings = 0L
        repeat(entries.toInt()) {
            label(1024)
            when (val type = b.int) {
                8 -> skip(b.long)
                9 -> {
                    val element = b.int
                    val count = b.long
                    require(count in 0..1_000_000)
                    if (element == 8) {
                        strings += count
                        require(strings <= 1_000_000)
                        repeat(count.toInt()) { skip(b.long) }
                    } else skip(count * width(element))
                }
                else -> skip(width(type).toLong())
            }
        }
        return List(tensors.toInt()) {
            val name = label(1024)
            val rank = b.int.also { require(it in 1..4) }
            val shape = List(rank) { b.long.also { require(it in 1..Int.MAX_VALUE.toLong()) } }
            skip(12)
            GgufTensor(name, shape)
        }
    }
}
