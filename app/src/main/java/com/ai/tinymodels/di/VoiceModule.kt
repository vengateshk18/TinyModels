package com.ai.tinymodels.di

import com.ai.tinymodels.core.voice.NaturalVoiceHost
import com.ai.tinymodels.core.voice.SupertonicEngine
import com.ai.tinymodels.data.addons.AddOn
import com.ai.tinymodels.data.addons.AddOnStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Module
@InstallIn(SingletonComponent::class)
object VoiceModule {
    @Provides @Singleton
    fun provideNaturalVoices(addOns: AddOnStore): NaturalVoiceHost =
        NaturalVoiceHost(Dispatchers.Default, CoroutineScope(SupervisorJob() + Dispatchers.Default)) {
            SupertonicEngine.open { addOns.file(AddOn.NATURAL_VOICES, it) }
        }
}
