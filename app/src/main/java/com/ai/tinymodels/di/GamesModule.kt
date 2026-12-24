package com.ai.tinymodels.di

import android.content.Context
import androidx.room.Room
import com.ai.tinymodels.data.daily.DailyChallengeStore
import com.ai.tinymodels.data.games.GameSessionDao
import com.ai.tinymodels.data.games.GamesDatabase
import com.ai.tinymodels.data.games.LocalXoOpponent
import com.ai.tinymodels.data.games.RoomGameSessionStore
import com.ai.tinymodels.data.games.RoomXoGameRepository
import com.ai.tinymodels.domain.daily.DailyChallengeSource
import com.ai.tinymodels.domain.games.GameRecordSource
import com.ai.tinymodels.domain.games.GameSessionStore
import com.ai.tinymodels.domain.games.XoGameRepository
import com.ai.tinymodels.domain.games.XoOpponent
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlin.random.Random

@Module
@InstallIn(SingletonComponent::class)
abstract class GamesModule {
    @Binds abstract fun bindGames(impl: RoomXoGameRepository): XoGameRepository
    @Binds abstract fun bindOpponent(impl: LocalXoOpponent): XoOpponent
    @Binds abstract fun bindSessions(impl: RoomGameSessionStore): GameSessionStore
    @Binds abstract fun bindRecords(impl: RoomGameSessionStore): GameRecordSource

    @Binds abstract fun bindChallenge(impl: DailyChallengeStore): DailyChallengeSource

    companion object {
        @Provides @Singleton
        fun provideGamesDatabase(@ApplicationContext context: Context): GamesDatabase =
            Room.databaseBuilder(context, GamesDatabase::class.java, GamesDatabase.NAME).build()

        @Provides fun provideGameSessions(db: GamesDatabase): GameSessionDao = db.sessions()

        /** Secrets and question order; tests pass a seeded generator instead. */
        @Provides fun provideGameRandom(): Random = Random.Default
    }
}
