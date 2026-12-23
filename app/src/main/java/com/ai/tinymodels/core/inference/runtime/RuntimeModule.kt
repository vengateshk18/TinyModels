package com.ai.tinymodels.core.inference.runtime

import android.content.Context
import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.imagegen.ImageRuntimeReservation
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.core.inference.gguf.GgufMetadataReader
import com.ai.tinymodels.llama.LlamaNative
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Wires the model runtimes. Adding a new runtime (e.g. GGUF/llama.cpp later)
 * is one constructor parameter + one entry in the list here.
 */
@Module
@InstallIn(SingletonComponent::class)
object RuntimeModule {

    @Provides
    fun imageRuntimeReservation(modelManager: ModelManager): ImageRuntimeReservation = modelManager

    @Provides
    @Singleton
    fun runtimeRegistry(
        litertLmRuntime: LitertLmRuntime,
        ggufRuntime: GgufRuntime,
        @ApplicationContext context: Context
    ): RuntimeRegistry {
        val gguf = GgufEngineSelector(
            own = LlamaRuntime(LlamaNative) { MemoryUtils.snapshot(context) },
            bundled = ggufRuntime,
            architectureOf = { file -> runCatching { GgufMetadataReader.read(file).architecture }.getOrNull() }
        )
        return RuntimeRegistry(listOf(litertLmRuntime, gguf))
    }
}
