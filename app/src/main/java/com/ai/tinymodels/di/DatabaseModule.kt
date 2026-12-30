package com.ai.tinymodels.di

import android.content.Context
import androidx.room.Room
import com.ai.tinymodels.core.database.ChatDao
import com.ai.tinymodels.core.database.DownloadedModelDao
import com.ai.tinymodels.core.database.GeneratedImageDao
import com.ai.tinymodels.core.database.ImageModelDao
import com.ai.tinymodels.core.database.Migrations
import com.ai.tinymodels.core.database.ModelFileDao
import com.ai.tinymodels.core.database.TinyModelsDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): TinyModelsDatabase =
        Room.databaseBuilder(
            context.applicationContext,
            TinyModelsDatabase::class.java,
            TinyModelsDatabase.NAME
        )
            .fallbackToDestructiveMigrationFrom(dropAllTables = true, *Migrations.WIPED_VERSIONS)
            .addMigrations(*Migrations.ALL)
            .build()

    @Provides
    fun provideDownloadedModelDao(db: TinyModelsDatabase): DownloadedModelDao =
        db.downloadedModelDao()

    @Provides
    fun provideModelFileDao(db: TinyModelsDatabase): ModelFileDao = db.modelFileDao()

    @Provides
    fun provideChatDao(db: TinyModelsDatabase): ChatDao = db.chatDao()

    @Provides
    fun provideGeneratedImageDao(db: TinyModelsDatabase): GeneratedImageDao = db.generatedImageDao()

    @Provides
    fun provideImageModelDao(db: TinyModelsDatabase): ImageModelDao = db.imageModelDao()
    @Provides
    fun provideHubImageManifestDao(db: TinyModelsDatabase): com.ai.tinymodels.core.database.HubImageManifestDao =
        db.hubImageManifestDao()
}
