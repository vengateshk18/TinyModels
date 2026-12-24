package com.ai.tinymodels.feature.storage

import com.ai.tinymodels.data.imagegen.expiredGenerationFiles
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.util.concurrent.TimeUnit

object StorageCalculator {
    fun sumBytes(files: List<File>): Long = files.sumOf { if (it.isFile) it.length() else 0L }

    fun directorySize(dir: File): Long = sumBytes(filesUnder(dir))

    /** Files.walk does not follow links. A failed enumeration must not be reported as zero used. */
    internal fun filesUnder(root: File): List<File> {
        val path = root.toPath()
        if (Files.notExists(path, NOFOLLOW_LINKS)) return emptyList()
        return Files.walk(path).use { paths ->
            paths.iterator().asSequence()
                .filter { Files.isRegularFile(it, NOFOLLOW_LINKS) }
                .map { it.toFile() }
                .toList()
        }
    }

    /** Validate again at deletion time, not just when the confirmation was opened. */
    internal fun deleteFile(root: File, file: File) {
        val base = root.toPath().toAbsolutePath().normalize()
        val path = file.toPath().toAbsolutePath().normalize()
        check(file.toPath() == path && path != base && path.startsWith(base) && !Files.isSymbolicLink(base))
        check(Files.isRegularFile(path, NOFOLLOW_LINKS))
        check(path.toRealPath() == base.toRealPath().resolve(base.relativize(path)))
        Files.delete(path)
    }

    /** The engine, SDKs and shared PDF exports also use cacheDir. Never sweep that directory. */
    internal fun expiredTemporaryFiles(cache: File, now: Long = System.currentTimeMillis()): List<File> {
        val cutoff = now - TimeUnit.DAYS.toMillis(1)
        val camera = filesUnder(File(cache, "camera_images")).filter {
            it.name.startsWith("camera_") && it.extension == "jpg"
        }
        val voice = checkNotNull(cache.listFiles()).filter {
            it.name.startsWith("voice_tts_") && it.extension == "wav" &&
                Files.isRegularFile(it.toPath(), NOFOLLOW_LINKS)
        }
        return (camera + voice).filter { it.lastModified() in 1 until cutoff } +
            expiredGenerationFiles(cache, cutoff)
    }

    fun findPartFiles(modelsRoot: File): List<File> =
        filesUnder(modelsRoot).filter { it.name.endsWith(".part") }

    fun findOrphanModelFiles(modelsRoot: File, trackedAbsolutePaths: Set<String>): List<File> =
        filesUnder(modelsRoot).filter { !it.name.endsWith(".part") && it.absolutePath !in trackedAbsolutePaths }
}
