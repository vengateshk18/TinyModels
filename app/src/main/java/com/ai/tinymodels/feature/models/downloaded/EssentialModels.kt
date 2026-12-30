package com.ai.tinymodels.feature.models.downloaded

import android.content.Context
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.core.imagegen.ImageSafetyWeights
import com.ai.tinymodels.data.addons.AddOnState
import com.ai.tinymodels.data.addons.AddOnStore
import com.ai.tinymodels.data.addons.PictureCheckDownload
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.ai.tinymodels.domain.voice.VoiceCatalog
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** The helper models of the app's features, wherever each of them is kept. */
@Singleton
internal class EssentialModels @Inject constructor(
    @ApplicationContext context: Context,
    private val addOns: AddOnStore,
    private val settings: SettingsRepository,
) {
    private val check = PictureCheckDownload(
        // Leaving the screen must not stop a download that takes a few seconds.
        CoroutineScope(SupervisorJob() + Dispatchers.IO), Dispatchers.IO, ImageSafetyWeights.BYTES,
        verified = { ImageSafetyWeights.isVerified(context) },
        partial = { ImageSafetyWeights.partialBytes(context) },
        freeBytes = { context.noBackupFilesDir.usableSpace },
        download = { ImageSafetyWeights.download(context, it) },
        remove = { ImageSafetyWeights.remove(context) },
    )

    /** Only the ones this build has a feature for. */
    val all: List<Essential> = Essential.entries.filter { it != Essential.IMAGE_CHECK || BuildConfig.IMAGE_STUDIO_PREVIEW }

    fun observe(which: Essential): Flow<AddOnState> = which.addOn?.let(addOns::observe) ?: check.state

    fun observeAll(): Flow<List<EssentialModel>> = combine(all.map(::observe)) { states ->
        all.mapIndexed { index, which -> EssentialModel(which, states[index]) }
    }

    fun refresh() = check.refresh()

    suspend fun download(which: Essential) { which.addOn?.let { addOns.download(it) } ?: check.start() }

    /** Keeps what has arrived. */
    fun pause(which: Essential) { which.addOn?.let(addOns::cancel) ?: check.pause() }

    suspend fun discard(which: Essential) { which.addOn?.let { addOns.discard(it) } ?: check.remove() }

    suspend fun remove(which: Essential) {
        which.addOn?.let { addOns.remove(it) } ?: check.remove()
        // Without its file the chosen natural voice would stay silent; the phone's own voice speaks instead.
        if (which == Essential.VOICES) settings.getSettings().voice.let {
            if (VoiceCatalog.speaker(it.voiceId) != null) settings.setVoicePreferences(it.copy(voiceId = ""))
        }
    }
}
