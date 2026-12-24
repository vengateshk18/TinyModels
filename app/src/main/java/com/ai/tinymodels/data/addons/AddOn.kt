package com.ai.tinymodels.data.addons

import com.ai.tinymodels.R
import com.ai.tinymodels.domain.games.chess.ChessModel
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** One file of an optional download. [sha256] is null only where the publisher gives none. */
data class AddOnFile(val name: String, val url: String, val bytes: Long, val sha256: String?)

private const val NATURAL_VOICES_URL = "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/" +
    "resolve/cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4/"

private fun naturalVoiceFile(name: String, bytes: Long, sha256: String) = AddOnFile(name, NATURAL_VOICES_URL + name, bytes, sha256)

/**
 * Model files a feature needs but most people do not, so they are fetched on request. Data only:
 * Google Play does not allow downloading code. Every link names one exact version.
 */
enum class AddOn(val key: String, val title: Int, val files: List<AddOnFile>) {
    /** multilingual-e5-small, MIT licence: finds text by meaning in about 100 languages, Tamil and Hindi included. */
    DOCUMENT_SEARCH("document-search", R.string.documents_search_model, listOf(
        AddOnFile(
            "multilingual-e5-small-q8_0.gguf",
            "https://huggingface.co/TwinSunsLLC/multilingual-e5-small-gguf/resolve/main/multilingual-e5-small-q8_0.gguf",
            132_439_008, "e011debc1208e31bf7b6aebee2d9fc8bd2ca11694a77ed66ac9d0c9d0a877c93"
        )
    )),
    /** Supertonic 3 by Supertone, OpenRAIL-M licence: 10 voices in 31 languages, without Tamil. */
    NATURAL_VOICES("natural-voices", R.string.voice_natural_title, listOf(
        naturalVoiceFile("duration_predictor.int8.onnx", 3_700_147, "c3eb91414d5ff8a7a239b7fe9e34e7e2bf8a8140d8375ffb14718b1c639325db"),
        naturalVoiceFile("text_encoder.int8.onnx", 36_416_150, "c7befd5ea8c3119769e8a6c1486c4edc6a3bc8365c67621c881bbb774b9902ff"),
        naturalVoiceFile("vector_estimator.int8.onnx", 78_400_833, "20cd86fa5c6effedfda0e7cffe5b0569ca401c440a0c3a1d72bf39286c0db3fd"),
        naturalVoiceFile("vocoder.int8.onnx", 25_991_073, "e923d60f53f95eb1ce235f1dc33ec56d9c057823c96fa6f8acf98f32b0da6152"),
        naturalVoiceFile("unicode_indexer.bin", 262_144, "8402ca48e5189a8950138580b0fff64db6f072f24ac07cd54ba8b2fbb9883b30"),
        naturalVoiceFile("voice.bin", 517_168, "67d5209b0ee8ce6c74105ffbe12fe6a7628aea3b4ba2fcb308a4a67938a93ce8")
    )),
    /** LFM2.5-230M-Chess, LFM Open License v1.0. It answers with moves only, so it is kept away from the chat models. */
    CHESS("chess", R.string.chess_model_title, listOf(
        AddOnFile(
            ChessModel.FILE_NAME,
            "https://huggingface.co/${ChessModel.MODEL_ID}/resolve/04c020ebef1109bb7d65aed77bf1d7b6e626cc4b/${ChessModel.FILE_NAME}",
            ChessModel.SIZE_BYTES, "612507910b8160bced1cac27a8b177f06beba41327692c08e7e840acbe52b213"
        )
    ));

    val bytes: Long get() = files.sumOf(AddOnFile::bytes)

    companion object {
        fun from(key: String?): AddOn? = entries.firstOrNull { it.key == key }
    }
}

/** The download does not match what the publisher released. */
class DamagedAddOn(name: String) : IOException("$name does not match its checksum")

/** Puts files in [folder] one by one. A file only gets its real name once it is complete and checked. */
internal class AddOnInstaller(
    private val folder: File,
    private val download: suspend (url: String, part: File, total: Long, progress: (Long) -> Unit) -> Unit
) {
    fun file(name: String) = File(folder, name)

    fun installed(files: List<AddOnFile>): Boolean = files.all { file(it.name).length() == it.bytes }

    fun bytesUsed(): Long = folder.listFiles()?.sumOf(File::length) ?: 0L

    fun remove() {
        folder.deleteRecursively()
    }

    suspend fun install(files: List<AddOnFile>, progress: (done: Long, total: Long) -> Unit) {
        val total = files.sumOf(AddOnFile::bytes)
        var finished = 0L
        folder.mkdirs()
        for (wanted in files) {
            val target = file(wanted.name)
            if (target.length() != wanted.bytes) {
                val part = File(folder, wanted.name + ".part")
                download(wanted.url, part, wanted.bytes) { progress(finished + it.coerceAtMost(wanted.bytes), total) }
                if (part.length() != wanted.bytes || (wanted.sha256 != null && sha256(part) != wanted.sha256)) {
                    part.delete()
                    throw DamagedAddOn(wanted.name)
                }
                target.delete()
                if (!part.renameTo(target)) throw IOException("Could not save ${wanted.name}")
            }
            finished += wanted.bytes
            progress(finished, total)
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
