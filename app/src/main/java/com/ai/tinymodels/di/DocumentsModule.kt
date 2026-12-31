package com.ai.tinymodels.di

import android.content.Context
import androidx.room.Room
import com.ai.tinymodels.core.inference.embedding.EmbedderHost
import com.ai.tinymodels.core.inference.embedding.NativeTextEmbedder
import com.ai.tinymodels.data.addons.AddOn
import com.ai.tinymodels.data.addons.AddOnStore
import com.ai.tinymodels.data.documents.DocumentDao
import com.ai.tinymodels.data.documents.DocumentsDatabase
import com.ai.tinymodels.llama.LlamaNative
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DocumentsModule {
    @Provides @Singleton
    fun provideDocumentsDatabase(@ApplicationContext context: Context): DocumentsDatabase =
        Room.databaseBuilder(context, DocumentsDatabase::class.java, DocumentsDatabase.NAME)
            .addMigrations(DocumentsDatabase.MIGRATION_1_2).build()

    @Provides fun provideDocuments(db: DocumentsDatabase): DocumentDao = db.documents()

    @Provides @Singleton
    fun provideEmbedder(addOns: AddOnStore): EmbedderHost {
        val file = { addOns.file(AddOn.DOCUMENT_SEARCH, AddOn.DOCUMENT_SEARCH.files.single().name) }
        return EmbedderHost({ addOns.installed(AddOn.DOCUMENT_SEARCH) }) { NativeTextEmbedder.open(LlamaNative, file().absolutePath) }
    }
}
