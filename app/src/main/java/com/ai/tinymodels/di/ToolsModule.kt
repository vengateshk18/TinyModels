package com.ai.tinymodels.di

import android.content.Context
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.data.skills.SkillRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ToolsModule {
    /** Imported SKILL.md files live in app-private storage. */
    @Provides
    @Singleton
    fun skillRepository(@ApplicationContext context: Context, dispatchers: DispatcherProvider): SkillRepository =
        SkillRepository(File(context.filesDir, "skills"), dispatchers.io)
}
