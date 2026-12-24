package com.ai.tinymodels.data.imagegen

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.Inflater

/**
 * The native encoder emits non-interlaced RGB(A) PNGs. Keep only validated pixel chunks:
 * a backend may have embedded raw prompts, thumbnails, EXIF or other identifying text.
 * Private copies get one authenticated, encrypted recipe; exports get no metadata at all.
 */
internal object GalleryPng {
    private val signature = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)
    private const val LIMIT = 8 * 1024 * 1024

    fun copy(source: File, destination: File, width: Int, height: Int, metadata: String? = null) {
        require(width in 64..1024 && height in 64..1024 && source.length() in 1..LIMIT.toLong())
        DataInputStream(source.inputStream().buffered()).use { input ->
            DataOutputStream(destination.outputStream().buffered()).use { out ->
                require(ByteArray(8).also(input::readFully).contentEquals(signature))
                out.write(signature)
                val inflater = Inflater()
                try {
                    val buffer = ByteArray(8192)
                    var lineBytes = 0
                    var count = 0
                    var remaining = source.length() - 8
                    while (true) {
                        val size = input.readInt()
                        remaining -= 12L + size
                        require(size >= 0 && remaining >= 0)
                        val type = ByteArray(4).also(input::readFully)
                        val name = String(type, Charsets.US_ASCII)
                        val bytes = ByteArray(size).also(input::readFully)
                        val crc = input.readInt()
                        require(crc == checksum(type, bytes))
                        if (lineBytes == 0) require(name == "IHDR")
                        when (name) {
                            "IHDR" -> {
                                require(lineBytes == 0 && size == 13)
                                val header = ByteBuffer.wrap(bytes)
                                require(header.int == width && header.int == height)
                                require(bytes[8].toInt() == 8 && bytes[10].toInt() == 0 &&
                                    bytes[11].toInt() == 0 && bytes[12].toInt() == 0)
                                lineBytes = 1 + width * when (bytes[9].toInt()) {
                                    2 -> 3
                                    6 -> 4
                                    else -> error("Unsupported PNG color type")
                                }
                            }
                            "IDAT" -> {
                                inflater.setInput(bytes)
                                while (!inflater.needsInput() && !inflater.finished()) {
                                    val n = inflater.inflate(buffer)
                                    require(n > 0 || inflater.finished() || inflater.needsInput())
                                    require(count + n <= lineBytes * height)
                                    // Each scan line starts with one of the five PNG filter codes.
                                    var position = (lineBytes - count % lineBytes) % lineBytes
                                    while (position < n) {
                                        require(buffer[position].toInt() in 0..4)
                                        position += lineBytes
                                    }
                                    count += n
                                }
                                require(inflater.remaining == 0)
                            }
                            "IEND" -> {
                                require(size == 0 && remaining == 0L && input.read() == -1)
                                require(inflater.finished() && count == lineBytes * height)
                                if (metadata != null) {
                                    val text = "TinyModels\u0000$metadata".toByteArray(Charsets.US_ASCII)
                                    val key = "tEXt".toByteArray(Charsets.US_ASCII)
                                    out.writeInt(text.size)
                                    out.write(key)
                                    out.write(text)
                                    out.writeInt(checksum(key, text))
                                }
                            }
                            else -> {
                                require(type[0].toInt() and 32 != 0) // Never skip unknown critical chunks.
                                continue
                            }
                        }
                        out.writeInt(size)
                        out.write(type)
                        out.write(bytes)
                        out.writeInt(crc)
                        if (name == "IEND") break
                    }
                } finally {
                    inflater.end()
                }
            }
        }
    }

    private fun checksum(type: ByteArray, bytes: ByteArray) =
        CRC32().apply { update(type); update(bytes) }.value.toInt()
}
