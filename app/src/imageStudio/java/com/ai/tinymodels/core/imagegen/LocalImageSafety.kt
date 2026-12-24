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

/** CPU only, bounded decode; the only input is the newly rendered private PNG. */
internal object LocalImageSafety {
    private const val SIDE = 384
    private const val PIXELS = SIDE * SIDE
    private const val MAX_RENDER_SIDE = 1024

    fun classify(context: Context, png: File): ImageSafetyVerdict {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(png.path, bounds)
        if (bounds.outWidth !in 1..MAX_RENDER_SIDE || bounds.outHeight !in 1..MAX_RENDER_SIDE ||
            bounds.outMimeType != "image/png"
        ) return ImageSafetyVerdict.UNAVAILABLE
        val bitmap = BitmapFactory.decodeFile(png.path, BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: return ImageSafetyVerdict.UNAVAILABLE
        val inputs = try {
            val side = minOf(bitmap.width, bitmap.height)
            safetySquares(bitmap.width, bitmap.height).map { (left, top) ->
            val crop = Bitmap.createBitmap(bitmap, left, top, side, side)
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
            }
        } finally {
            bitmap.recycle()
        }
        val weights = ImageSafetyWeights.file(context).inputStream().use { stream ->
            check(stream.channel.size() == ImageSafetyWeights.BYTES)
            stream.channel.map(FileChannel.MapMode.READ_ONLY, 0, ImageSafetyWeights.BYTES)
        }
        check(ImageSafetyWeights.isVerifiedMappedBuffer(weights))
        val environment = OrtEnvironment.getEnvironment("TinyModelsImageSafety")
        return OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            options.setInterOpNumThreads(1)
            options.setMemoryPatternOptimization(false)
            options.setCPUArenaAllocator(false)
            environment.createSession(weights, options).use { session ->
                combinedVerdict(inputs.map { input ->
                    OnnxTensor.createTensor(environment, input, longArrayOf(1L, 3L, SIDE.toLong(), SIDE.toLong())).use { tensor ->
                        session.run(mapOf(session.inputNames.single() to tensor)).use { result ->
                            val logits = (result[0].value as? Array<*>)?.singleOrNull() as? FloatArray
                            if (logits == null) ImageSafetyVerdict.UNAVAILABLE else imageSafetyVerdict(logits)
                        }
                    }
                })
            }
        }
    }
}
