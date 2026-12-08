package com.ai.tinymodels.di

import com.ai.tinymodels.data.discover.DiscoverRepository
import com.ai.tinymodels.data.discover.DiscoverSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class DiscoverModule {
    @Binds abstract fun bindSource(repository: DiscoverRepository): DiscoverSource
}
