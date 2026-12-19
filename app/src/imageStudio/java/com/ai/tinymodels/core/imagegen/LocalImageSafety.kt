package com.ai.tinymodels.core.imagegen

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.security.MessageDigest

/** CPU only, bounded decode; the only input is the newly rendered private PNG. */
internal object LocalImageSafety {
    private const val SIDE = 384
    private const val PIXELS = SIDE * SIDE
    private const val WEIGHTS = "image-safety/marqo-nsfw-384.onnx"
    private const val BYTES = 22_527_617L
    private const val MAX_RENDER_SIDE = 1024
    private const val SHA256 = "7b81155313d894bba3a3b9bace059a6da2a0c509d10cea43fcb0b3c5a4edd26d"

    fun classify(context: Context, png: File): ImageSafetyVerdict {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(png.path, bounds)
        if (bounds.outWidth !in 1..MAX_RENDER_SIDE || bounds.outHeight !in 1..MAX_RENDER_SIDE ||
            bounds.outMimeType != "image/png"
        ) return ImageSafetyVerdict.UNAVAILABLE
        val bitmap = BitmapFactory.decodeFile(png.path, BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: return ImageSafetyVerdict.UNAVAILABLE
        val input = try {
            val side = minOf(bitmap.width, bitmap.height)
            val crop = Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
            try {
                val scaled = Bitmap.createScaledBitmap(crop, SIDE, SIDE, true)
                try {
                    val colors = IntArray(PIXELS)
                    scaled.getPixels(colors, 0, SIDE, 0, 0, SIDE, SIDE)
                    ByteBuffer.allocateDirect(PIXELS * 3 * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
                        .asFloatBuffer().apply {
                            for (shift in intArrayOf(16, 8, 0)) {
                                for (pixel in colors) put(((pixel ushr shift) and 255) / 127.5f - 1f)
                            }
                            flip()
                        }
                } finally {
                    if (scaled !== crop) scaled.recycle()
                }
            } finally {
                if (crop !== bitmap) crop.recycle()
            }
        } finally {
            bitmap.recycle()
        }
        val weights = context.assets.openFd(WEIGHTS).use { asset ->
            check(asset.length == BYTES)
            asset.createInputStream().use { stream ->
                stream.channel.map(FileChannel.MapMode.READ_ONLY, asset.startOffset, BYTES)
            }
        }
        val modelDigest = MessageDigest.getInstance("SHA-256")
        modelDigest.update(weights.asReadOnlyBuffer())
        check(modelDigest.digest().joinToString("") { "%02x".format(it) } == SHA256)
        val environment = OrtEnvironment.getEnvironment("TinyModelsImageSafety")
        return OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            options.setInterOpNumThreads(1)
            options.setMemoryPatternOptimization(false)
            options.setCPUArenaAllocator(false)
            environment.createSession(weights, options).use { session ->
                OnnxTensor.createTensor(environment, input, longArrayOf(1L, 3L, SIDE.toLong(), SIDE.toLong())).use { tensor ->
                    session.run(mapOf(session.inputNames.single() to tensor)).use { result ->
                        val logits = (result[0].value as? Array<*>)?.singleOrNull() as? FloatArray
                        if (logits == null) ImageSafetyVerdict.UNAVAILABLE else imageSafetyVerdict(logits)
                    }
                }
            }
        }
    }
}
