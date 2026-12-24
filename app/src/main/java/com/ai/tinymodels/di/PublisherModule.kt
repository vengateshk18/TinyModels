package com.ai.tinymodels.di

import android.content.Context
import com.ai.tinymodels.data.publishers.PublisherAvatarRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.io.IOException
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

@Module
@InstallIn(SingletonComponent::class)
object PublisherModule {
    /** A 404 means "no such publisher or logo"; any other failure is a network problem and is retried later. */
    @Provides
    @Singleton
    fun publisherAvatars(@ApplicationContext context: Context, client: OkHttpClient): PublisherAvatarRepository {
        suspend fun fetch(url: String): ByteArray? = withContext(Dispatchers.IO) {
            client.newCall(Request.Builder().url(url).header("Accept", "*/*").build()).execute().use { response ->
                when {
                    response.isSuccessful -> response.body?.bytes()
                    response.code == 404 -> null
                    else -> throw IOException("HTTP ${response.code}")
                }
            }
        }
        return PublisherAvatarRepository(
            directory = File(context.cacheDir, "publisher-avatars"),
            fetchText = { url -> fetch(url)?.toString(Charsets.UTF_8) },
            fetchBytes = { url -> fetch(url) },
            clock = System::currentTimeMillis,
        )
    }
}
