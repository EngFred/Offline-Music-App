package com.engfred.musicplayer.feature_automix.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.engfred.musicplayer.feature_automix.data.local.AutoMixAnalysisDao
import com.engfred.musicplayer.feature_automix.data.local.AutoMixDatabase
import com.engfred.musicplayer.feature_automix.data.repository.AutoMixRepositoryImpl
import com.engfred.musicplayer.feature_automix.domain.analysis.TrackAnalyzer
import com.engfred.musicplayer.feature_automix.domain.repository.AutoMixRepository
import com.engfred.musicplayer.feature_automix.data.analysis.LocalTrackAnalyzer
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import javax.inject.Qualifier

private val Context.autoMixPreferences by preferencesDataStore(name = "auto_mix_preferences")

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AutoMixPreferences

@Module
@InstallIn(SingletonComponent::class)
abstract class AutoMixBindings {
    @Binds
    @Singleton
    abstract fun bindAutoMixRepository(impl: AutoMixRepositoryImpl): AutoMixRepository

    @Binds
    @Singleton
    abstract fun bindTrackAnalyzer(impl: LocalTrackAnalyzer): TrackAnalyzer
}

@Module
@InstallIn(SingletonComponent::class)
object AutoMixProviders {
    @Provides
    @Singleton
    @AutoMixPreferences
    fun provideAutoMixPreferences(
        @ApplicationContext context: Context
    ): DataStore<Preferences> = context.autoMixPreferences

    @Provides
    @Singleton
    fun provideAutoMixDatabase(
        @ApplicationContext context: Context
    ): AutoMixDatabase = Room.databaseBuilder(
        context,
        AutoMixDatabase::class.java,
        "auto_mix_analysis.db"
    ).build()

    @Provides
    @Singleton
    fun provideAnalysisDao(database: AutoMixDatabase): AutoMixAnalysisDao = database.analysisDao()
}
